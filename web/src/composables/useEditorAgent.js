import { ref, computed, watch, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import { useMessage, useDialog } from 'naive-ui'
import { api, postJson } from '../api'

/** 编辑器 AI Agent 会话、SSE 流、@ 提及与聊天输入状态。 */
export function useEditorAgent({ draftId, refreshAfterAgentChange }) {
  const { t } = useI18n()
  const message = useMessage()
  const dialog = useDialog()

const sessions = ref([])
const activeSessionId = ref('')
const session = ref(null)
const chatInput = ref('')
const sending = ref(false)
const mentionOptions = ref([])
const pendingMentions = ref([])
const mentionMenuOpen = ref(false)
const mentionMenuForced = ref(false)
const mentionQuery = ref('')
const expandedTools = ref({})
const chatScrollEl = ref(null)
let eventSource = null
let pollTimer = null
let lastSessionSig = ''


const isRunning = computed(() => session.value?.status === 'running')
const isWindow = computed(() => session.value?.status === 'waiting_user')
const statusType = computed(() => {
  const s = session.value?.status
  if (s === 'running') return 'info'
  if (s === 'error') return 'error'
  if (s === 'cancelled') return 'warning'
  if (s === 'waiting_user') return 'warning'
  return 'success'
})

const mentionCatalog = computed(() => {
  const list = Array.isArray(mentionOptions.value) ? mentionOptions.value : []
  return list.filter(o => o && o.type).map(o => {
    const isCategory = !o.id
    let label = o.label || o.id || o.type
    if (isCategory) {
      const key = `editor.chat.mentions.types.${o.type}`
      const translated = t(key)
      if (translated !== key) label = translated
    }
    let hint = o.hint || ''
    if (isCategory) {
      const hkey = `editor.chat.mentions.hints.${o.type}`
      const translated = t(hkey)
      if (translated !== hkey) hint = translated
    }
    return { ...o, id: o.id || '', displayLabel: label, displayHint: hint, token: `@${label}` }
  })
})

const filteredMentions = computed(() => {
  const all = mentionCatalog.value
  const q = mentionQuery.value.trim().toLowerCase()
  if (!q) return all
  return all.filter(m =>
    `${m.displayLabel || ''} ${m.type || ''} ${m.id || ''} ${m.displayHint || ''}`.toLowerCase().includes(q)
  )
})

const awaitingStageConfirm = computed(() => {
  const s = session.value
  if (!s || s.status !== 'idle') return false
  const plan = s.plan || []
  const hasNext = plan.some(p => p.status === 'pending' || p.status === 'blocked')
  const msgs = s.messages || []
  const last = msgs[msgs.length - 1]
  return hasNext && last && last.role === 'assistant' && last.kind === 'final'
})


function toggleTool(id) {
  expandedTools.value = { ...expandedTools.value, [id]: !expandedTools.value[id] }
}

async function loadSessions() {
  if (!draftId.value) return
  try {
    sessions.value = (await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/sessions`)) || []
    if (activeSessionId.value && sessions.value.some(s => s.id === activeSessionId.value)) {
      await selectSession(activeSessionId.value)
    } else if (sessions.value.length) {
      await selectSession(sessions.value[0].id)
    } else {
      activeSessionId.value = ''
      session.value = null
    }
  } catch (e) { /* ignore */ }
}

function resetSessionSignature() {
  lastSessionSig = ''
}

function closeStream() {
  if (eventSource) {
    try { eventSource.close() } catch (e) { /* ignore */ }
    eventSource = null
  }
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

function sessionSignature(s) {
  if (!s) return ''
  const msgs = s.messages || []
  const last = msgs.length ? msgs[msgs.length - 1] : null
  return `${s.status}|${msgs.length}|${last?.id || ''}|${(s.plan || []).map(p => p.status).join(',')}`
}

function applySession(s) {
  if (!s) return
  const prevSig = lastSessionSig
  session.value = s
  const sig = sessionSignature(s)
  lastSessionSig = sig
  if (sig !== prevSig) {
    const msgs = s.messages || []
    const last = msgs[msgs.length - 1]
    const changeTools = ['write_file', 'patch_file', 'delete_file', 'validate_scenario']
    const toolTouched = last && (
      (last.role === 'tool' && last.ok && changeTools.includes(last.tool)) ||
      (last.kind === 'tool_call' && changeTools.includes(last.tool))
    )
    if (toolTouched) {
      refreshAfterAgentChange()
    }
    const listItem = sessions.value.find(x => x.id === s.id)
    if (listItem) {
      listItem.status = s.status
      listItem.title = s.title
      listItem.updatedAt = s.updatedAt
      listItem.messageCount = msgs.length
      listItem.plan = s.plan || []
      listItem.usage = s.usage || {}
    }
    scrollChat()
  }
}

async function loadMentionOptions() {
  if (!draftId.value) {
    mentionOptions.value = []
    return
  }
  try {
    mentionOptions.value = (await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/mentions`)) || []
  } catch (e) {
    mentionOptions.value = []
  }
}

function mentionLabelFor(mm) {
  if (!mm) return ''
  if (!mm.id) {
    const key = `editor.chat.mentions.types.${mm.type}`
    const translated = t(key)
    return translated === key ? (mm.label || mm.type) : translated
  }
  const hit = mentionCatalog.value.find(o => o.type === mm.type && o.id === mm.id)
  if (hit) return hit.displayLabel
  return mm.label || `${mm.type}:${mm.id}`
}

function toggleMentionMenu() {
  mentionMenuOpen.value = !mentionMenuOpen.value
  mentionMenuForced.value = mentionMenuOpen.value
  mentionQuery.value = ''
}

function closeMentionMenu() {
  mentionMenuOpen.value = false
  mentionMenuForced.value = false
  mentionQuery.value = ''
}

function selectMention(opt) {
  const already = pendingMentions.value.some(m => m.type === opt.type && (m.id || '') === (opt.id || ''))
  if (!already) {
    pendingMentions.value = [...pendingMentions.value, {
      type: opt.type, id: opt.id || '', label: opt.displayLabel, hint: opt.displayHint
    }]
  }
  if (!mentionMenuForced.value) {
    chatInput.value = (chatInput.value || '').replace(/@([^\s@]*)$/, '').replace(/\s+$/, '')
  }
  mentionMenuOpen.value = false
  mentionMenuForced.value = false
  mentionQuery.value = ''
  nextTick(() => {
    const el = document.getElementById('editor-chat-input')
    if (el) el.focus()
  })
}

function removeMention(idx) {
  pendingMentions.value = pendingMentions.value.filter((_, i) => i !== idx)
}

function scrollChat() {
  nextTick(() => {
    const el = chatScrollEl.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

function connectStream() {
  closeStream()
  if (!draftId.value || !activeSessionId.value) return
  try {
    const url = `/api/editor/drafts/${encodeURIComponent(draftId.value)}/sessions/${encodeURIComponent(activeSessionId.value)}/stream`
    eventSource = new EventSource(url)
    eventSource.addEventListener('session', e => {
      try { applySession(JSON.parse(e.data)) } catch (err) { /* ignore */ }
    })
  } catch (e) { /* SSE not available: polling below still works */ }
  pollTimer = setInterval(async () => {
    if (!draftId.value || !activeSessionId.value) return
    try {
      const s = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/sessions/${encodeURIComponent(activeSessionId.value)}`)
      applySession(s)
    } catch (e) { /* ignore */ }
  }, 1500)
}

async function selectSession(id) {
  if (!id) return
  activeSessionId.value = id
  lastSessionSig = ''
  try {
    const s = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/sessions/${encodeURIComponent(id)}`)
    applySession(s)
    connectStream()
  } catch (e) {
    message.error(e.message)
  }
}

async function createSession(silent = false) {
  if (!draftId.value) return null
  try {
    const s = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/sessions`, {})
    sessions.value = (await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/sessions`)) || []
    activeSessionId.value = s.id
    lastSessionSig = ''
    applySession(s)
    connectStream()
    if (!silent) message.success(t('editor.chat.created'))
    return s
  } catch (e) {
    message.error(e.message)
    return null
  }
}

function deleteSession(sid) {
  dialog.warning({
    title: t('editor.chat.deleteTitle'),
    content: t('editor.chat.deleteConfirm'),
    positiveText: t('common.confirm'),
    negativeText: t('common.cancel'),
    onPositiveClick: async () => {
      try {
        await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/sessions/${encodeURIComponent(sid)}`, { method: 'DELETE' })
        if (activeSessionId.value === sid) {
          activeSessionId.value = ''
          session.value = null
          closeStream()
        }
        await loadSessions()
      } catch (e) { message.error(e.message) }
    }
  })
}

async function sendChat() {
  const text = chatInput.value.trim()
  const mentions = pendingMentions.value.map(m => ({ type: m.type, id: m.id || '', label: m.label || '' }))
  if ((!text && !mentions.length) || !draftId.value || sending.value || isRunning.value) return
  sending.value = true
  try {
    let sid = activeSessionId.value
    if (!sid) {
      const s = await createSession(true)
      if (!s) return
      sid = s.id
    }
    const s = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/sessions/${encodeURIComponent(sid)}/messages`, { message: text, mentions })
    chatInput.value = ''
    pendingMentions.value = []
    mentionMenuOpen.value = false
    mentionMenuForced.value = false
    mentionQuery.value = ''
    applySession(s)
    connectStream()
  } catch (e) {
    message.error(t('editor.chat.sendError', { msg: e.message }))
  } finally {
    sending.value = false
  }
}

async function cancelChat() {
  if (!activeSessionId.value) return
  try {
    const s = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/sessions/${encodeURIComponent(activeSessionId.value)}/cancel`, {})
    applySession(s)
  } catch (e) { message.error(e.message) }
}

async function retryChat() {
  if (!activeSessionId.value || isRunning.value) return
  try {
    const s = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/sessions/${encodeURIComponent(activeSessionId.value)}/retry`, {})
    applySession(s)
    connectStream()
  } catch (e) { message.error(e.message) }
}

function useQuickPrompt(kind) {
  chatInput.value = t(`editor.chat.quick.${kind}`)
  nextTick(() => {
    const el = document.getElementById('editor-chat-input')
    if (el) el.focus()
  })
}

function answerAsk(option) {
  if (isRunning.value) return
  chatInput.value = option
  sendChat()
}

function confirmNextStage() {
  if (isRunning.value) return
  chatInput.value = t('editor.chat.stageConfirmPrompt')
  sendChat()
}

watch(chatInput, (val) => {
  if (mentionMenuForced.value) return
  const m = /@([^\s@]*)$/.exec(val || '')
  if (m) {
    mentionQuery.value = m[1]
    mentionMenuOpen.value = true
  } else {
    mentionMenuOpen.value = false
  }
})


  return {
    sessions, activeSessionId, session, chatInput, sending,
    mentionOptions, pendingMentions, mentionMenuOpen, mentionMenuForced, mentionQuery,
    expandedTools, chatScrollEl,
    isRunning, isWindow, statusType, mentionCatalog, filteredMentions, awaitingStageConfirm,
    loadSessions, closeStream, loadMentionOptions, mentionLabelFor, toggleMentionMenu, closeMentionMenu,
    selectMention, removeMention, scrollChat, selectSession, createSession, deleteSession,
    sendChat, cancelChat, retryChat, useQuickPrompt, answerAsk, confirmNextStage, toggleTool,
    resetSessionSignature,
  }
}
