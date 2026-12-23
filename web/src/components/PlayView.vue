<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import { useMessage, useDialog } from 'naive-ui'
import {
  NButton, NInput, NSelect, NTabs, NTabPane, NTag, NSpin, NEmpty, NAlert
} from 'naive-ui'
import {
  ArrowLeft, UserRoundPen, Download, RotateCcw, History, Send, Sparkles,
  Clock3, MapPin, Backpack, Users, Flag, Compass, ListTree, Brain, Eye,
  BookOpen, ChevronRight, Save, Map
} from 'lucide-vue-next'
import LanguageSwitch from './LanguageSwitch.vue'
import PlayerCardModal from './PlayerCardModal.vue'
import PlaySidePanel from './PlaySidePanel.vue'
import RollbackModal from './RollbackModal.vue'
import SaveSlotsModal from './SaveSlotsModal.vue'
import { fetchEventSource } from '@microsoft/fetch-event-source'
import { api, postJson } from '../api'
import { usePlaySocial } from '../composables/usePlaySocial'

const emit = defineEmits(['portal'])
const { t, locale } = useI18n()
const message = useMessage()
const dialog = useDialog()

const health = ref(null)
const meta = ref({ name: '', nodes: 0, locations: {}, regionParents: {}, endings: {} })
const state = ref(null)
const snapshots = ref({ availableSteps: 0, currentTurn: 0, snapshots: [] })
const snapshotsError = ref(false)
const events = ref([])
const facts = ref({ facts: [], clues: [], people: [], threats: [] })
const memories = ref([])
const impressions = ref({})
const factsError = ref('')
const memoriesError = ref('')
const impressionsError = ref('')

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
const codex = ref({ currentId: '', regions: [], factions: [], items: [], people: [] })
const codexError = ref('')
const logEl = ref(null)
const previewInfo = ref({ preview: false })

const llmLabel = computed(() => {
  if (!health.value) return ''
  return health.value.llm === 'mock'
    ? t('play.llmMock', { model: health.value.model })
    : t('play.llmModel', { model: health.value.model })
})

const clockText = computed(() => formatClock(state.value?.clock))
const availableSteps = computed(() => Number(snapshots.value?.availableSteps || 0))
const rollbackInfoText = computed(() => {
  if (snapshotsError.value) return t('play.rollbackInfoUnavailable')
  const turn = snapshots.value?.currentTurn ?? 0
  const avail = availableSteps.value
  return avail > 0
    ? t('play.rollbackAvailable', { steps: avail, turn })
    : t('play.rollbackNone', { turn })
})
const locationText = computed(() => {
  const st = state.value
  if (!st) return '—'
  return (st.data && st.data.location) || meta.value.locations?.[st.location] || st.location || '—'
})
// 当前地区及上级地区的名称链（根 → 当前），用于向玩家展示 浙江 › 温州 › 鹿城 的地区分级
const locationPath = computed(() => {
  const st = state.value
  if (!st) return []
  const names = meta.value.locations || {}
  const parents = meta.value.regionParents || {}
  const chain = []
  const seen = new Set()
  let id = st.location || ''
  while (id && names[id] && !seen.has(id) && chain.length < 32) {
    seen.add(id)
    chain.unshift(names[id])
    id = parents[id] || ''
  }
  if (!chain.length) {
    const label = locationText.value
    return label && label !== '—' ? [label] : []
  }
  return chain
})
const endingTextValue = computed(() => {
  const st = state.value
  if (!st) return '—'
  return (st.data && st.data.ending) || '—'
})
const inventory = computed(() => state.value?.data?.inventory || [])
const npcList = computed(() => {
  const ns = state.value?.data?.npcStatus || {}
  return Object.keys(ns).map(k => ({ name: k, status: translateNpcStatus(ns[k]) }))
})
const sideQuestList = computed(() => facts.value?.sideQuests || [])
const pendingProposalList = computed(() => state.value?.pendingProposals || [])
const playerGoalList = computed(() => state.value?.goals || [])
const outgoingProposalList = computed(() => state.value?.outgoingProposals || [])
const privateMessageList = computed(() => state.value?.privateMessages || [])
const privateTargets = computed(() => state.value?.privateTargets || [])
const {
  conditionalProposalId, conditionalText, privateReplyId, privateReplyText,
  privateComposeOpen, privateTarget, privateDraft,
  proposalComposeOpen, proposalTarget, proposalTopic, proposalArgument, proposalOffer,
  proposalGoal, proposalSteps, proposalBusy, privateTargetOptions,
  startConditional, cancelConditional, startPrivateReply, cancelPrivateReply,
  startPrivateCompose, startProposalCompose, cancelProposalCompose, submitProposal,
  cancelPrivateCompose, sendPrivateMessage, replyPrivateMessage, decideProposal,
} = usePlaySocial({ busy, privateTargets, refreshState, refreshEvents, refreshFacts })
function questStatusLabel(s) {
  const key = `play.sideQuests.status.${s || 'active'}`
  const label = t(key)
  return label === key ? (s || '') : label
}
const peopleList = computed(() => {
  const source = (codex.value.people && codex.value.people.length) ? codex.value.people : (facts.value.people || [])
  return source.map(p => ({
    ...p,
    statusLabel: p.status ? translatePersonStatus(p.status) : ''
  }))
})
const impressionsList = computed(() => {
  const imps = impressions.value || {}
  return Object.keys(imps).map(k => {
    const v = imps[k] || {}
    return {
      key: k,
      name: v.knownAs || v.name || k,
      attitude: v.attitude ? translateAttitude(v.attitude) : '',
      knowsIdentity: !!v.knowsIdentity,
      secretCount: Array.isArray(v.knowsSecretIds) ? v.knowsSecretIds.length : 0,
      summary: v.summary || v.text || v.impression || ''
    }
  })
})

function formatClock(c) {
  if (!c) return ''
  const hh = String(c.hour ?? 0).padStart(2, '0')
  const mm = String(c.minute ?? 0).padStart(2, '0')
  return locale.value === 'en'
    ? `Day ${c.day ?? 1} · ${hh}:${mm}`
    : `第${c.day ?? 1}天 ${hh}:${mm}`
}

function formatTime(h) {
  return formatClock({ day: h.day, hour: h.hour, minute: h.minute })
}

function translateNpcStatus(s) {
  const key = s || 'free'
  return t(`play.status.${key}`) === `play.status.${key}` ? key : t(`play.status.${key}`)
}
function translatePersonStatus(s) {
  const key = String(s || '')
  return t(`play.facts.status.${key}`) === `play.facts.status.${key}` ? key : t(`play.facts.status.${key}`)
}
function translateAttitude(a) {
  const key = String(a || '')
  return t(`play.impressions.attitude.${key}`) === `play.impressions.attitude.${key}` ? key : t(`play.impressions.attitude.${key}`)
}
function optionKindLabel(kind) {
  const key = `play.optionKinds.${kind}`
  const label = t(key)
  return label === key ? (kind || '') : label
}

function metaEnding(id) {
  if (!id) return ''
  return meta.value.endings?.[id] || t('play.gameEnding', { id })
}

function entryLabel(e) {
  switch (e.role) {
    case 'player':
      return e.turnNo != null ? t('play.playerTurn', { turn: e.turnNo }) : t('play.you')
    case 'gm':
      if (e.current) return t('play.currentScene', { turn: e.turn })
      return e.clock ? t('play.gmTime', { time: formatClock(e.clock) }) : t('play.gm')
    case 'scene': return t('play.scene')
    case 'system': return t('play.system')
    case 'error': return t('play.error')
    case 'hint': return t('play.hint')
    default: return ''
  }
}

async function scrollLog() {
  await nextTick()
  if (logEl.value) logEl.value.scrollTop = logEl.value.scrollHeight
}

function pushEntry(entry) {
  entries.value.push(entry)
  scrollLog()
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

function setDocumentTitle() {
  document.title = meta.value.name || t('play.defaultTitle')
}

async function loadMeta() {
  const r = await api('/api/meta')
  meta.value = r || meta.value
  setDocumentTitle()
}

async function refreshState() {
  const st = await api('/api/state')
  state.value = st
}

async function refreshEvents() {
  try {
    events.value = (await api('/api/events')) || []
  } catch (e) {
    events.value = []
  }
}

async function refreshSnapshots() {
  try {
    snapshots.value = (await api('/api/snapshots')) || snapshots.value
    snapshotsError.value = false
  } catch (e) {
    snapshotsError.value = true
  }
}

async function refreshFacts() {
  try {
    facts.value = (await api('/api/facts')) || facts.value
    factsError.value = ''
  } catch (e) {
    factsError.value = t('common.loadFailed', { msg: e.message })
  }
}

async function refreshMemories() {
  try {
    memories.value = (await api('/api/memories')) || []
    memoriesError.value = ''
  } catch (e) {
    memoriesError.value = t('common.loadFailed', { msg: e.message })
  }
}

async function refreshImpressions() {
  try {
    const d = await api('/api/impressions')
    impressions.value = d?.impressions || {}
    impressionsError.value = ''
  } catch (e) {
    impressionsError.value = t('common.loadFailed', { msg: e.message })
  }
}

async function refreshCodex() {
  try {
    const d = await api('/api/codex')
    codex.value = d || { currentId: '', regions: [], factions: [], items: [], people: [] }
    codexError.value = ''
  } catch (e) {
    codexError.value = t('common.loadFailed', { msg: e.message })
  }
}

async function refreshSideData() {
  await Promise.allSettled([refreshEvents(), refreshSnapshots(), refreshFacts(), refreshMemories(), refreshImpressions(), refreshCodex()])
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
    if (!history.length && (r.turnNo || 0) > 0 && r.legacyNoOptions) {
      entries.value.push({ role: 'hint', text: t('play.legacyHint') })
    }
  }
  scrollLog()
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
    scrollLog()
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
        let data = {}
        try { data = ev.data ? JSON.parse(ev.data) : {} } catch (e) { data = {} }
        if (ev.event === 'stage') {
          loadingStage.value = data.stage || ''
          updateLoadingText(sec)
        } else if (ev.event === 'result') {
          applyResult(data)
        } else if (ev.event === 'error') {
          streamError = data.error || 'error'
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
      scrollLog()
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
        pushEntry({ role: 'system', text: t('play.resetDone') })
      } catch (e) {
        message.error(t('play.resetFailed', { msg: e.message }))
      }
    }
  })
}

function openRollback() {
  if (busy.value) return
  if (availableSteps.value <= 0) {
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

watch(locale, () => setDocumentTitle())

onMounted(() => {
  disposed = false
  initPlay()
})

onBeforeUnmount(() => {
  disposed = true
  clearTurnPoll()
})
</script>

<template>
  <div class="play-screen">
    <header class="topbar play-topbar">
      <NButton quaternary size="small" class="back-btn" @click="emit('portal')">
        <template #icon><ArrowLeft :size="16" /></template>
        {{ t('play.backPortal') }}
      </NButton>
      <div class="brand-mark small"><Compass :size="16" /></div>
      <div class="play-title-wrap">
        <h1 class="scenario-title">{{ meta.name || t('play.defaultTitle') }}</h1>
        <span v-if="clockText" class="meta-text">{{ clockText }} · {{ t('play.status.turn') }} {{ state?.data?.turnNo ?? 0 }}</span>
      </div>
      <span class="spacer"></span>
      <template v-if="previewInfo?.preview">
        <NTag size="small" type="warning" round :bordered="false" class="preview-tag">
          <template #icon><Eye :size="12" /></template>
          {{ t('play.previewBadge') }}
        </NTag>
        <NButton size="small" type="warning" secondary @click="exitPreview">
          {{ t('play.exitPreview') }}
        </NButton>
      </template>
      <LanguageSwitch />
      <NTag v-if="llmLabel" size="small" round :bordered="false" class="llm-tag">
        <template #icon><Sparkles :size="12" /></template>
        {{ llmLabel }}
      </NTag>
      <NButton size="small" secondary :disabled="busy" @click="openSaveModal">
        <template #icon><Save :size="14" /></template>
        {{ t('play.saveSlots') }}
      </NButton>
      <NButton size="small" secondary :disabled="busy" @click="openPlayerCard">
        <template #icon><UserRoundPen :size="14" /></template>
        {{ t('play.customProtagonist') }}
      </NButton>
      <a
        class="ghost-link"
        :class="{ disabled: busy }"
        :href="busy ? undefined : '/api/scenario/export'"
        :download="busy ? undefined : ''"
        :aria-disabled="busy ? 'true' : 'false'"
      >
        <Download :size="14" /> {{ t('play.exportScenario') }}
      </a>
      <NButton size="small" secondary :disabled="busy" @click="confirmReset">
        <template #icon><RotateCcw :size="14" /></template>
        {{ t('play.resetGame') }}
      </NButton>
    </header>

    <main class="play-main">
      <section class="story-panel">
        <div ref="logEl" class="story-log">
          <div
            v-for="(e, idx) in entries"
            :key="idx"
            class="log-entry"
            :class="`role-${e.role}`"
          >
            <div v-if="entryLabel(e)" class="entry-label">{{ entryLabel(e) }}</div>
            <div v-if="e.role === 'ending'" class="ending-box">
              <Flag :size="18" />
              <span>{{ e.text }}</span>
            </div>
            <div v-else class="entry-text">{{ e.text }}</div>
          </div>
          <div v-if="!entries.length && !loadingText" class="empty-log">
            <NEmpty :description="t('play.loadingMeta')" />
          </div>
        </div>

        <div class="story-bottom">
          <div v-if="loadingText" class="loading-line">
            <span class="pulse-dot"></span>{{ loadingText }}
          </div>
          <div v-if="privateMessageList.length" class="goal-proposals private-messages">
            <div class="goal-proposals-title">{{ t('play.privateMessages.title') }}</div>
            <div v-for="m in privateMessageList" :key="m.id" class="goal-proposal private-message">
              <div class="goal-proposal-head"><b>{{ t('play.privateMessages.from') }} {{ m.fromName }}</b></div>
              <div class="goal-proposal-text">{{ m.text }}</div>
              <template v-if="privateReplyId === m.id">
                <NInput
                  v-model:value="privateReplyText"
                  size="small"
                  type="textarea"
                  :autosize="{ minRows: 1, maxRows: 3 }"
                  :placeholder="t('play.privateMessages.replyPlaceholder')"
                  :disabled="busy"
                />
                <div class="goal-proposal-actions">
                  <NButton size="tiny" type="primary" :disabled="busy" @click="replyPrivateMessage(m)">{{ t('play.privateMessages.reply') }}</NButton>
                  <NButton size="tiny" secondary :disabled="busy" @click="cancelPrivateReply">{{ t('play.goals.cancel') }}</NButton>
                </div>
              </template>
              <div v-else class="goal-proposal-actions">
                <NButton size="tiny" secondary :disabled="busy" @click="startPrivateReply(m)">{{ t('play.privateMessages.reply') }}</NButton>
              </div>
            </div>
          </div>
          <div v-if="outgoingProposalList.length" class="goal-proposals outgoing-proposals">
            <div class="goal-proposals-title">{{ t('play.goals.outgoingTitle') }}</div>
            <div v-for="op in outgoingProposalList" :key="op.id" class="goal-proposal">
              <div class="goal-proposal-head"><b>{{ t('play.goals.youTo') }} {{ op.to }}：{{ op.topic }}</b></div>
              <div v-if="op.suggestedGoal" class="goal-proposal-meta">{{ t('play.goals.suggestedGoal') }}：{{ op.suggestedGoal }}</div>
              <div class="goal-proposal-meta">{{ t('play.goals.waitingAI') }}</div>
            </div>
          </div>
          <div v-if="pendingProposalList.length" class="goal-proposals">
            <div class="goal-proposals-title">{{ t('play.goals.pendingTitle') }}</div>
            <div class="goal-proposals-hint">{{ t('play.goals.responseHint') }}</div>
            <div v-for="p in pendingProposalList" :key="p.id" class="goal-proposal">
              <div class="goal-proposal-head">
                <b>{{ t('play.goals.from') }} {{ p.from }}：{{ p.topic }}</b>
              </div>
              <div v-if="p.argument" class="goal-proposal-text">{{ p.argument }}</div>
              <div v-if="p.offer" class="goal-proposal-meta">{{ t('play.goals.offer') }}：{{ p.offer }}</div>
              <div v-if="p.suggestedGoal" class="goal-proposal-meta">{{ t('play.goals.suggestedGoal') }}：{{ p.suggestedGoal }}</div>
              <ul v-if="p.suggestedSteps?.length" class="goal-steps">
                <li v-for="(st, i) in p.suggestedSteps" :key="i">{{ st }}</li>
              </ul>
              <template v-if="conditionalProposalId === p.id">
                <NInput
                  v-model:value="conditionalText"
                  size="small"
                  :placeholder="t('play.goals.conditionPlaceholder')"
                  :disabled="busy"
                />
                <div class="goal-proposal-actions">
                  <NButton size="tiny" type="primary" :disabled="busy" @click="decideProposal(p, 'conditional')">{{ t('play.goals.confirmConditional') }}</NButton>
                  <NButton size="tiny" secondary :disabled="busy" @click="cancelConditional">{{ t('play.goals.cancel') }}</NButton>
                </div>
              </template>
              <div v-else class="goal-proposal-actions">
                <NButton size="tiny" type="primary" :disabled="busy" @click="decideProposal(p, 'accepted')">{{ t('play.goals.accept') }}</NButton>
                <NButton size="tiny" secondary :disabled="busy" @click="startConditional(p)">{{ t('play.goals.conditional') }}</NButton>
                <NButton size="tiny" secondary :disabled="busy" @click="decideProposal(p, 'rejected')">{{ t('play.goals.reject') }}</NButton>
              </div>
            </div>
          </div>
          <div v-if="options.length" class="options-row">
            <button
              v-for="(o, idx) in options"
              :key="idx"
              type="button"
              class="option-chip"
              :disabled="busy || finished"
              @click="send(o.text)"
            >
              <span class="option-kind">{{ optionKindLabel(o.kind) }}</span>
              <span>{{ o.text }}</span>
              <ChevronRight :size="14" class="option-arrow" />
            </button>
          </div>
          <div v-if="proposalComposeOpen && privateTargetOptions.length" class="private-composer proposal-composer">
            <div class="private-composer-head">
              <span class="private-composer-title">{{ t('play.goals.composeTitle') }}</span>
              <span class="private-composer-hint">{{ t('play.goals.composeHint') }}</span>
            </div>
            <div class="proposal-help">
              <div>{{ t('play.goals.composeHelp') }}</div>
              <div class="proposal-example">{{ t('play.goals.composeExample') }}</div>
            </div>
            <div class="proposal-composer-fields">
              <label>
                <span>{{ t('play.goals.fieldTarget') }}</span>
                <NSelect
                  v-model:value="proposalTarget"
                  size="small"
                  :options="privateTargetOptions"
                  :placeholder="t('play.goals.targetPlaceholder')"
                  :disabled="busy || proposalBusy"
                />
              </label>
              <label>
                <span>{{ t('play.goals.fieldTopic') }}</span>
                <NInput v-model:value="proposalTopic" size="small" :maxlength="80" :placeholder="t('play.goals.topic')" :disabled="busy || proposalBusy" />
              </label>
              <label class="span2">
                <span>{{ t('play.goals.fieldGoal') }}</span>
                <NInput v-model:value="proposalGoal" size="small" :maxlength="160" :placeholder="t('play.goals.suggestedGoalOptional')" :disabled="busy || proposalBusy" />
              </label>
              <label class="span2">
                <span>{{ t('play.goals.fieldOffer') }}</span>
                <NInput v-model:value="proposalOffer" size="small" :maxlength="200" :placeholder="t('play.goals.offerOptional')" :disabled="busy || proposalBusy" />
              </label>
              <label class="span2">
                <span>{{ t('play.goals.fieldArgument') }}</span>
                <NInput
                  v-model:value="proposalArgument"
                  type="textarea"
                  size="small"
                  :maxlength="300"
                  :autosize="{ minRows: 2, maxRows: 4 }"
                  :placeholder="t('play.goals.argument')"
                  :disabled="busy || proposalBusy"
                />
              </label>
              <label class="span2">
                <span>{{ t('play.goals.fieldSteps') }}</span>
                <NInput
                  v-model:value="proposalSteps"
                  type="textarea"
                  size="small"
                  :autosize="{ minRows: 2, maxRows: 4 }"
                  :placeholder="t('play.goals.suggestedSteps')"
                  :disabled="busy || proposalBusy"
                />
              </label>
            </div>
            <div class="private-composer-actions">
              <NButton size="tiny" type="primary" :loading="proposalBusy" :disabled="busy" @click="submitProposal">{{ t('play.goals.sendProposal') }}</NButton>
              <NButton size="tiny" secondary :disabled="proposalBusy" @click="cancelProposalCompose">{{ t('common.cancel') }}</NButton>
            </div>
          </div>
          <div v-if="privateComposeOpen && privateTargetOptions.length" class="private-composer">
            <div class="private-composer-head">
              <span class="private-composer-title">{{ t('play.privateMessages.composeTitle') }}</span>
              <span class="private-composer-hint">{{ t('play.privateMessages.composeHint') }}</span>
            </div>
            <div class="private-composer-fields">
              <NSelect
                v-model:value="privateTarget"
                size="small"
                :options="privateTargetOptions"
                :placeholder="t('play.privateMessages.targetPlaceholder')"
                :disabled="busy"
              />
              <NInput
                v-model:value="privateDraft"
                size="small"
                type="textarea"
                :autosize="{ minRows: 1, maxRows: 3 }"
                :placeholder="t('play.privateMessages.textPlaceholder')"
                :disabled="busy"
              />
            </div>
            <div class="private-composer-actions">
              <NButton size="tiny" type="primary" :disabled="busy" @click="sendPrivateMessage">{{ t('play.privateMessages.send') }}</NButton>
              <NButton size="tiny" secondary :disabled="busy" @click="cancelPrivateCompose">{{ t('common.cancel') }}</NButton>
            </div>
          </div>
          <div class="input-row">
            <NInput
              v-model:value="inputText"
              type="textarea"
              :autosize="{ minRows: 1, maxRows: 4 }"
              :placeholder="t('play.inputPlaceholder')"
              :disabled="inputDisabled"
              @keydown="onInputKeydown"
            />
            <NButton
              v-if="privateTargetOptions.length && !finished"
              secondary
              size="large"
              :disabled="busy || proposalBusy"
              @click="proposalComposeOpen ? cancelProposalCompose() : startProposalCompose()"
            >
              {{ t('play.goals.propose') }}
            </NButton>
            <NButton
              v-if="privateTargetOptions.length && !finished"
              secondary
              size="large"
              :disabled="busy || proposalBusy"
              @click="privateComposeOpen ? cancelPrivateCompose() : startPrivateCompose()"
            >
              {{ t('play.privateMessages.compose') }}
            </NButton>
            <NButton
              type="primary"
              size="large"
              :loading="busy"
              :disabled="inputDisabled || !inputText.trim()"
              @click="send()"
            >
              <template #icon><Send :size="16" /></template>
              {{ t('play.send') }}
            </NButton>
          </div>
        </div>
      </section>

      <PlaySidePanel
        :side-tab="sideTab"
        :rollback-info-text="rollbackInfoText"
        :available-steps="availableSteps"
        :busy="busy"
        :clock-text="clockText"
        :location-text="locationText"
        :location-path="locationPath"
        :state="state"
        :meta="meta"
        :ending-text-value="endingTextValue"
        :inventory="inventory"
        :npc-list="npcList"
        :player-goal-list="playerGoalList"
        :facts-error="factsError"
        :codex-error="codexError"
        :codex="codex"
        :side-quest-list="sideQuestList"
        :facts="facts"
        :people-list="peopleList"
        :memories-error="memoriesError"
        :memories="memories"
        :impressions-error="impressionsError"
        :impressions-list="impressionsList"
        :events="events"
        @update:side-tab="sideTab = $event"
        @rollback="openRollback"
      />
    </main>

    <PlayerCardModal v-model:show="playerModal" @saved="onPlayerCardSaved" />
    <SaveSlotsModal v-model:show="saveModal" @loaded="onSaveLoaded" />
    <RollbackModal
      v-model:show="rollbackModal"
      :current-turn="Number(snapshots.currentTurn || 0)"
      :available="availableSteps"
      @confirmed="onRolledBack"
    />
  </div>
</template>
