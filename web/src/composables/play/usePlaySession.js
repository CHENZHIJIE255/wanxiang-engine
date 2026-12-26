import { computed, ref, onMounted, onBeforeUnmount } from 'vue'
import { fetchEventSource } from '@microsoft/fetch-event-source'
import { api, postJson } from '../../api'

/** 游玩页会话区：开场装载、SSE 回合、轮询、重置/回滚/存档弹窗交互。 */
export function usePlaySession({ data, t, message, dialog, onReset, onTurnSettled }) {
  const {
    health, meta, state, snapshots, facts, codex,
    refreshState, refreshSideData, loadMeta, metaEnding
  } = data

  const entries = ref([])
  const options = ref([])
  const inputText = ref('')
  const busy = ref(false)
  const loadingText = ref('')
  const loadingStage = ref('')
  let loadingSec = 0
  const finished = ref(false)
  const inputDisabled = computed(() => finished.value || busy.value)
  let turnPollTimer = null
  let disposed = false
  const sideTab = ref('status')
  const playerModal = ref(false)
  const rollbackModal = ref(false)
  const saveModal = ref(false)
  const previewInfo = ref({ preview: false })

  function pushEntry(entry) {
    entries.value.push(entry)
  }

  function stageLabel(stage) {
    if (!stage) return ''
    const key = `play.stages.${stage}`
    const label = t(key)
    return label === key ? stage : label
  }

  function updateLoadingText(sec) {
    loadingSec = sec
    if (loadingStage.value) {
      loadingText.value = t('play.stageLine', { stage: stageLabel(loadingStage.value), sec })
    } else {
      loadingText.value = t('play.thinking', { sec })
    }
  }

  function applyScene(r) {
    entries.value = []
    const history = r.history || []
    finished.value = !!r.finished
    if (history.length) {
      for (const h of history) {
        if (h.input) entries.value.push({ role: 'player', text: h.input, turnNo: h.turnNo })
        if (h.narration) entries.value.push({ role: 'gm', text: h.narration, clock: { day: h.day, hour: h.hour, minute: h.minute } })
      }
    } else if ((r.turnNo || 0) > 0 && r.narration) {
      entries.value.push({ role: 'gm', text: r.narration, current: true, turn: r.turnNo })
    } else if (r.scene) {
      entries.value.push({ role: 'scene', text: r.scene })
    }
    if (r.finished) {
      entries.value.push({ role: 'ending', text: r.ending ? metaEnding(r.ending) : t('play.gameEnded') })
      options.value = []
    } else {
      options.value = r.options || []
    }
  }

  async function loadPreviewStatus() {
    try {
      previewInfo.value = (await api('/api/editor/preview')) || { preview: false }
    } catch (e) {
      previewInfo.value = { preview: false }
    }
  }

  async function exitPreview() {
    try {
      await postJson('/api/editor/preview/stop', {})
      location.hash = '#editor'
    } catch (e) {
      message.error(e.message)
    }
  }

  function clearTurnPoll() {
    if (turnPollTimer) {
      clearTimeout(turnPollTimer)
      turnPollTimer = null
    }
  }

  function scheduleTurnPoll() {
    clearTurnPoll()
    turnPollTimer = setTimeout(async () => {
      turnPollTimer = null
      if (disposed) return
      try {
        const ts = await api('/api/turn/status')
        if (disposed) return
        if (ts?.running) scheduleTurnPoll()
        else await initPlay()
      } catch (e) {
        if (!disposed) scheduleTurnPoll()
      }
    }, 1500)
  }

  async function initPlay() {
    clearTurnPoll()
    busy.value = false
    finished.value = false
    entries.value = []
    options.value = []
    inputText.value = ''
    sideTab.value = 'status'
    loadingStage.value = ''
    loadingSec = 0
    loadingText.value = t('play.connecting')
    try {
      const h = await api('/api/health')
      health.value = h
      await loadMeta()
      if (disposed) return
      const ts = await api('/api/turn/status').catch(() => ({ running: false }))
      if (disposed) return
      if (ts?.running) {
        busy.value = true
        loadingStage.value = ''
        loadingText.value = t('play.turnStillRunning')
        scheduleTurnPoll()
        return
      }
      const r = await api('/api/scene')
      applyScene(r)
      await Promise.allSettled([refreshState(), refreshSideData(), loadPreviewStatus()])
      if (!disposed) loadingText.value = ''
    } catch (e) {
      loadingText.value = ''
      pushEntry({ role: 'error', text: t('play.loadFailed', { msg: e.message }) })
    }
  }

  function onInputKeydown(e) {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault()
      send()
    }
  }

  async function send(textArg) {
    if (busy.value || finished.value) return
    const text = (textArg ?? inputText.value).trim()
    if (!text) return
    busy.value = true
    inputText.value = ''
    options.value = []
    loadingStage.value = ''
    let sec = 0
    loadingText.value = t('play.thinking', { sec })
    const timer = setInterval(() => {
      sec += 1
      updateLoadingText(sec)
    }, 1000)
    pushEntry({ role: 'player', text })
    const ctl = new AbortController()
    const tid = setTimeout(() => ctl.abort(), 240000)
    let gotResult = false
    let streamError = ''
    const applyResult = (d) => {
      gotResult = true
      if (d.narration) pushEntry({ role: 'gm', text: d.narration })
      if (d.finished) {
        pushEntry({ role: 'ending', text: d.ending ? metaEnding(d.ending) : (d.message || t('play.gameEnded')) })
        finished.value = true
        options.value = []
      } else {
        options.value = d.options || []
      }
      if (Array.isArray(d.scheduledEvents) && d.scheduledEvents.length) {
        for (const ev of d.scheduledEvents) {
          const text = ev.notice || ev.event || ''
          if (text) pushEntry({ role: 'system', text: t('play.scheduledEventPush', { text }) })
        }
      }
    }
    try {
      await fetchEventSource('/api/turn/stream', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'Accept': 'text/event-stream' },
        body: JSON.stringify({ input: text }),
        signal: ctl.signal,
        openWhenHidden: true,
        async onopen(response) {
          const ct = response.headers.get('content-type') || ''
          if (response.ok && ct.includes('text/event-stream')) return
          let msg = `HTTP ${response.status}`
          try {
            const raw = await response.text()
            try {
              const j = JSON.parse(raw)
              msg = j.error || j.message || msg
            } catch (e) {
              if (raw && raw.length < 300) msg = raw.trim() || msg
            }
          } catch (e) { /* ignore */ }
          throw new Error(msg)
        },
        onmessage(ev) {
          let payload = {}
          try { payload = ev.data ? JSON.parse(ev.data) : {} } catch (e) { payload = {} }
          if (ev.event === 'stage') {
            loadingStage.value = payload.stage || ''
            updateLoadingText(sec)
          } else if (ev.event === 'result') {
            applyResult(payload)
          } else if (ev.event === 'error') {
            streamError = payload.error || 'error'
          }
        },
        onerror(err) {
          throw err
        }
      })
      if (!gotResult) {
        pushEntry({ role: 'error', text: streamError || t('play.streamInterrupted') })
      } else if (streamError) {
        pushEntry({ role: 'error', text: streamError })
      }
    } catch (e) {
      pushEntry({
        role: 'error',
        text: e.name === 'AbortError' ? t('play.turnTimeout') : (streamError || String(e.message || e))
      })
    } finally {
      clearTimeout(tid)
      clearInterval(timer)
      busy.value = false
      loadingText.value = ''
      loadingStage.value = ''
      if (!disposed) {
        await Promise.allSettled([refreshState(), refreshSideData()])
        if (onTurnSettled) {
          try { await onTurnSettled() } catch (e) { /* 战斗状态刷新失败不覆盖回合结果 */ }
        }
      }
    }
  }

  function openPlayerCard() {
    if (busy.value) return
    const st = state.value
    if ((st?.data?.turnNo || 0) > 0 || st?.data?.ending) {
      message.warning(t('play.playerCard.onlyTurn0'))
      return
    }
    playerModal.value = true
  }

  async function onPlayerCardSaved() {
    // after player card save, only state/inventory changed; scene options remain valid
    await refreshState()
  }

  function confirmReset() {
    if (busy.value) return
    dialog.warning({
      title: t('play.resetConfirmTitle'),
      content: t('play.resetConfirm'),
      positiveText: t('common.confirm'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        if (busy.value) return
        try {
          await api('/api/reset', { method: 'POST' })
          await initPlay()
          if (onReset) await onReset()
          pushEntry({ role: 'system', text: t('play.resetDone') })
        } catch (e) {
          message.error(t('play.resetFailed', { msg: e.message }))
        }
      }
    })
  }

  function openRollback() {
    if (busy.value) return
    if (data.availableSteps.value <= 0) {
      message.warning(t('play.rollbackModal.noSnapshots'))
      return
    }
    rollbackModal.value = true
  }

  async function onRolledBack({ steps, result }) {
    await initPlay()
    pushEntry({ role: 'system', text: t('play.rolledBack', { steps, turn: result.turnNo }) })
  }

  function openSaveModal() {
    if (busy.value) return
    saveModal.value = true
  }

  async function onSaveLoaded({ slot, result }) {
    await initPlay()
    pushEntry({ role: 'system', text: t('play.saveModal.loaded', { name: slot?.name || '', turn: result?.turnNo ?? 0 }) })
  }

  onMounted(() => {
    disposed = false
    initPlay()
  })

  onBeforeUnmount(() => {
    disposed = true
    clearTurnPoll()
  })

  return {
    entries, options, inputText, busy, loadingText, loadingStage, finished, inputDisabled,
    sideTab, playerModal, rollbackModal, saveModal, previewInfo,
    pushEntry, applyScene, exitPreview, initPlay, onInputKeydown, send,
    openPlayerCard, onPlayerCardSaved, confirmReset, openRollback, onRolledBack,
    openSaveModal, onSaveLoaded
  }
}
