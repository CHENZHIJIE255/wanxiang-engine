import { ref, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { useMessage, useDialog } from 'naive-ui'
import { api, postJson } from '../api'

/** 编辑器工作区：草稿/文件树/保存/校验/发布/修订/参考资料/SillyTavern 互操作。 */
export function useEditorWorkspace({ emit, draftId, agent }) {
  const { t, locale } = useI18n()
  const message = useMessage()
  const dialog = useDialog()
  const {
    sessions, session, activeSessionId, closeStream, resetSessionSignature,
    loadSessions, loadMentionOptions, pendingMentions, mentionMenuOpen, mentionMenuForced,
  } = agent

const drafts = ref([])
const libraryScenarios = ref([])
const draft = ref(null)
const files = ref([])
const collapsedFolders = ref({})
const references = ref([])
const selectedPath = ref('')
const fileContent = ref('')
const originalContent = ref('')
const fileExists = ref(true)
const fileLoading = ref(false)
const fileSaving = ref(false)
const saveState = ref('idle')
const lastSavedAt = ref(null)
let autoSaveTimer = null
const loading = ref(false)
const validation = ref(null)
const validating = ref(false)
const publishing = ref(false)
const previewing = ref(false)
const revisions = ref({ currentRevision: 0, revisions: [] })
const published = ref(null)
const helpModal = ref(false)
const diffModal = ref(false)
const diffLoading = ref(false)
const diffError = ref('')
const diffData = ref(null)

const scaffoldModal = ref(false)
const scaffoldKind = ref('region')
const scaffoldSubmitting = ref(false)
const scaffoldForm = ref({ id: '', name: '', role: '', description: '', commonKnowledge: '', secrets: '', parentId: null, regionId: null, currency: '', promptStage: '', control: 'AI', arcKind: 'SIDEQUEST', setStartArc: false, known: true })
const scaffoldRegionOptions = ref([])

const createModal = ref(false)
const creating = ref(false)
const createForm = ref({ mode: 'blank', sourceId: null, name: '', language: 'zh-CN' })
const publishModal = ref(false)
const publishForm = ref({ name: '', id: '', keepDraft: false })

const refDrag = ref(false)
const refInput = ref(null)
const refUploading = ref(false)
const refPreview = ref({ open: false, name: '', content: '' })

const tavernModal = ref(false)
const tavernFile = ref(null)
const tavernControl = ref('AI')
const tavernImportBook = ref(true)
const tavernRole = ref('')
const tavernImporting = ref(false)
const tavernCharacterId = ref('')
const tavernCharacters = ref([])

const dirty = computed(() => fileContent.value !== originalContent.value)
const jsonSyntaxError = computed(() => {
  if (!selectedPath.value?.endsWith('.json')) return null
  const text = fileContent.value
  if (!text.trim()) return null
  try {
    JSON.parse(text)
    return null
  } catch (e) {
    const msg = String(e?.message || e)
    let line = 0
    let col = 0
    let m = msg.match(/position\s+(\d+)/i)
    if (m) {
      const pos = Math.max(0, Math.min(Number(m[1]), text.length))
      const before = text.slice(0, pos)
      const parts = before.split('\n')
      line = parts.length
      col = parts[parts.length - 1].length + 1
    } else {
      m = msg.match(/line\s+(\d+)\s+column\s+(\d+)/i)
      if (m) {
        line = Number(m[1])
        col = Number(m[2])
      }
    }
    return { line, col, message: msg }
  }
})
const diffTitle = computed(() => {
  const d = diffData.value
  if (!d) return t('editor.diff.title')
  const prev = d.previousRevision == null ? '∅' : `r${d.previousRevision}`
  return t('editor.diff.titleRange', { prev, rev: `r${d.revision}` })
})
const saveStatusText = computed(() => {
  if (!selectedPath.value) return ''
  if (fileSaving.value || saveState.value === 'saving') return t('editor.saving')
  if (dirty.value) return t('editor.unsaved')
  if (lastSavedAt.value) return t('editor.savedAt', { time: fmtTime(lastSavedAt.value.toISOString()) })
  return ''
})
const currentRevision = computed(() => revisions.value?.currentRevision ?? draft.value?.revision ?? 0)
const errorCount = computed(() => validation.value?.errorCount ?? draft.value?.lastValidation?.errorCount ?? 0)
const warningCount = computed(() => validation.value?.warningCount ?? draft.value?.lastValidation?.warningCount ?? 0)
const hasErrors = computed(() => errorCount.value > 0)

function countTreeFiles(node) {
  return (node.children || []).reduce((n, c) => n + (c.type === 'folder' ? countTreeFiles(c) : 1), 0)
}

function sortTreeChildren(node) {
  if (!node.children) return
  node.children.sort((a, b) => {
    if (a.type !== b.type) return a.type === 'folder' ? -1 : 1
    return a.name.localeCompare(b.name)
  })
  for (const c of node.children) if (c.type === 'folder') sortTreeChildren(c)
  if (node.type === 'folder') node.count = countTreeFiles(node)
}

const fileTree = computed(() => {
  const root = { type: 'folder', name: '', path: '', children: [] }
  const folders = new Map([['', root]])
  for (const f of files.value) {
    const parts = String(f.path || '').split('/').filter(Boolean)
    if (!parts.length) continue
    let parent = root
    let parentPath = ''
    for (let i = 0; i < parts.length - 1; i++) {
      const segment = parts[i]
      const curPath = parentPath ? `${parentPath}/${segment}` : segment
      let node = folders.get(curPath)
      if (!node) {
        node = { type: 'folder', name: segment, path: curPath, children: [] }
        folders.set(curPath, node)
        parent.children.push(node)
      }
      parent = node
      parentPath = curPath
    }
    parent.children.push({
      type: 'file', name: parts[parts.length - 1], path: f.path,
      size: f.size, modified: f.modified
    })
  }
  sortTreeChildren(root)
  return root.children
})

const fileTreeRows = computed(() => {
  const rows = []
  const walk = (nodes, depth) => {
    for (const node of nodes) {
      if (node.type === 'folder') {
        const isOpen = !collapsedFolders.value[node.path]
        rows.push({ ...node, depth, isOpen })
        if (isOpen) walk(node.children, depth + 1)
      } else {
        rows.push({ ...node, depth })
      }
    }
  }
  walk(fileTree.value, 0)
  return rows
})

function toggleFolder(path) {
  collapsedFolders.value = {
    ...collapsedFolders.value,
    [path]: !collapsedFolders.value[path]
  }
}

function expandAncestors(path) {
  if (!path) return
  const parts = String(path).split('/')
  if (parts.length <= 1) return
  const next = { ...collapsedFolders.value }
  let cur = ''
  for (let i = 0; i < parts.length - 1; i++) {
    cur = cur ? `${cur}/${parts[i]}` : parts[i]
    if (next[cur]) delete next[cur]
  }
  collapsedFolders.value = next
}
const createModeOptions = computed(() => [
  { label: t('editor.create.blank'), value: 'blank' },
  { label: t('editor.create.copy'), value: 'copy' }
])
const languageOptions = computed(() => [
  { label: t('editor.langZh'), value: 'zh-CN' },
  { label: t('editor.langEn'), value: 'en' }
])
const sourceOptions = computed(() =>
  libraryScenarios.value.map(s => ({ label: `${s.name || s.id} (${s.id})`, value: s.id }))
)
const scaffoldControlOptions = computed(() => [
  { label: t('editor.scaffold.controlAI'), value: 'AI' },
  { label: t('editor.scaffold.controlPlayer'), value: 'PLAYER' }
])
const scaffoldArcKindOptions = computed(() => [
  { label: t('editor.scaffold.arcSide'), value: 'SIDEQUEST' },
  { label: t('editor.scaffold.arcMain'), value: 'MAIN' },
  { label: t('editor.scaffold.arcDaily'), value: 'DAILY' }
])
const scaffoldPromptStageOptions = computed(() => [
  { label: t('editor.scaffold.promptStageNone'), value: '' },
  { label: 'facts', value: 'facts' },
  { label: 'character_agent', value: 'character_agent' },
  { label: 'narrative', value: 'narrative' },
  { label: 'state', value: 'state' },
  { label: 'review', value: 'review' },
  { label: 'summarize', value: 'summarize' }
])
const tavernControlOptions = computed(() => [
  { label: t('editor.tavern.controlAI'), value: 'AI' },
  { label: t('editor.tavern.controlPlayer'), value: 'PLAYER' }
])
const tavernCharacterOptions = computed(() => tavernCharacters.value.map(c => ({ label: `${c.name || c.id} (${c.id})`, value: c.id })))


function fileHelp(path) {
  if (!path) return t('editor.fileHelp.noFile')
  if (path === 'scenario.json') return t('editor.fileHelp.scenario')
  if (path === 'world/world.json') return t('editor.fileHelp.world')
  if (path === 'world/overview.md') return t('editor.fileHelp.worldOverview')
  if (/^world\/regions\/[^/]+\.json$/.test(path)) return t('editor.fileHelp.regionJson')
  if (/^world\/factions\/[^/]+\.json$/.test(path)) return t('editor.fileHelp.factionJson')
  if (path.startsWith('world/regions/')) return t('editor.fileHelp.regionDoc')
  if (path.startsWith('world/factions/')) return t('editor.fileHelp.factionDoc')
  if (path.startsWith('world/items/')) return t('editor.fileHelp.itemDoc')
  if (/^characters\/[^/]+\/public\.json$/.test(path)) return t('editor.fileHelp.characterPublic')
  if (/^characters\/[^/]+\/secret\.json$/.test(path)) return t('editor.fileHelp.characterSecret')
  if (/^characters\/[^/]+\/relations\.jsonl$/.test(path)) return t('editor.fileHelp.characterRelations')
  if (/^arcs\/[^/]+\/arc\.json$/.test(path)) return t('editor.fileHelp.arc')
  if (/^arcs\/[^/]+\/cause\.md$/.test(path)) return t('editor.fileHelp.arcCause')
  if (/^arcs\/[^/]+\/truth\.md$/.test(path)) return t('editor.fileHelp.arcTruth')
  if (path.startsWith('templates/')) return t('editor.fileHelp.template')
  if (path.startsWith('prompts/')) return t('editor.fileHelp.promptExtra')
  return t('editor.fileHelp.other')
}

const selectedFileHelp = computed(() => fileHelp(selectedPath.value))

const guideItems = computed(() => [
  { file: 'scenario.json', required: true, desc: t('editor.fileHelp.scenario') },
  { file: 'world/world.json', required: true, desc: t('editor.fileHelp.world') },
  { file: 'world/regions/<id>.json', required: false, desc: t('editor.fileHelp.regionJson') },
  { file: 'world/factions/<id>.json', required: false, desc: t('editor.fileHelp.factionJson') },
  { file: 'world/overview.md', required: false, desc: t('editor.fileHelp.worldOverview') },
  { file: 'world/regions/<id>.md', required: false, desc: t('editor.fileHelp.regionDoc') },
  { file: 'world/factions/<id>.md', required: false, desc: t('editor.fileHelp.factionDoc') },
  { file: 'world/items/<key>.md', required: false, desc: t('editor.fileHelp.itemDoc') },
  { file: 'characters/<id>/public.json', required: true, desc: t('editor.fileHelp.characterPublic') },
  { file: 'characters/<id>/secret.json', required: true, desc: t('editor.fileHelp.characterSecret') },
  { file: 'characters/<id>/relations.jsonl', required: true, desc: t('editor.fileHelp.characterRelations') },
  { file: 'arcs/<id>/arc.json', required: true, desc: t('editor.fileHelp.arc') },
  { file: 'arcs/<id>/cause.md', required: false, desc: t('editor.fileHelp.arcCause') },
  { file: 'arcs/<id>/truth.md', required: false, desc: t('editor.fileHelp.arcTruth') },
  { file: 'templates/<name>.json', required: false, desc: t('editor.fileHelp.template') },
  { file: 'prompts/<name>.txt', required: false, desc: t('editor.fileHelp.promptExtra') }
])

function agentStatusLabel(s) {
  return t(`editor.chat.status.${s || 'idle'}`)
}

function draftValidationLabel(d) {
  const v = d?.lastValidation || {}
  if (!v.checkedAt) return t('editor.draftValidation.unchecked')
  if (v.valid) return t('editor.draftValidation.valid')
  return t('editor.draftValidation.errors', { n: v.errorCount ?? 0 })
}

function cancelAutoSave() {
  if (autoSaveTimer) {
    clearTimeout(autoSaveTimer)
    autoSaveTimer = null
  }
}

function fmtTime(iso) {
  if (!iso) return ''
  try {
    return new Date(iso).toLocaleTimeString(locale.value === 'en' ? 'en-US' : 'zh-CN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
  } catch (e) { return '' }
}

function fmtBytes(n) {
  if (n == null) return ''
  if (n < 1024) return `${n} B`
  return `${(n / 1024).toFixed(1)} KB`
}

function prettyJson(value) {
  try { return JSON.stringify(value, null, 2) } catch (e) { return String(value) }
}

function toolArgsPreview(args) {
  try {
    const s = JSON.stringify(args || {})
    return s.length > 120 ? s.slice(0, 120) + '…' : s
  } catch (e) { return '' }
}

// ---------------- 草稿列表 ----------------

async function loadDrafts() {
  loading.value = true
  try {
    drafts.value = (await api('/api/editor/drafts')) || []
    if (draftId.value && drafts.value.some(d => d.draftId === draftId.value)) {
      await selectDraft(draftId.value, false)
    } else if (drafts.value.length) {
      await selectDraft(drafts.value[0].draftId, false)
    } else {
      draft.value = null
      draftId.value = ''
      files.value = []
      references.value = []
      sessions.value = []
      session.value = null
      validation.value = null
      closeStream()
    }
  } catch (e) {
    message.error(t('common.loadFailed', { msg: e.message }))
  } finally {
    loading.value = false
  }
}

async function selectDraft(id, autoOpen = true) {
  if (!id) return
  if (autoOpen && dirty.value && selectedPath.value && id !== draftId.value) {
    const ok = await saveFile(true)
    if (!ok) return
  }
  cancelAutoSave()
  draftId.value = id
  localStorage.setItem('wanxiang.editor.draftId', id)
  lastSavedAt.value = null
  saveState.value = 'idle'
  closeStream()
  selectedPath.value = ''
  fileContent.value = ''
  originalContent.value = ''
  collapsedFolders.value = {}
  validation.value = null
  activeSessionId.value = ''
  session.value = null
  resetSessionSignature()
  try {
    const d = await api(`/api/editor/drafts/${encodeURIComponent(id)}`)
    draft.value = d
    files.value = d.files || []
    references.value = d.references || []
    if (d.lastValidation) validation.value = null
    await Promise.all([loadRevisions(), loadSessions()])
    loadMentionOptions()
    pendingMentions.value = []
    mentionMenuOpen.value = false
    mentionMenuForced.value = false
    const preferred = files.value.find(f => f.path === 'scenario.json') || files.value[0]
    if (preferred) await openFile(preferred.path, true)
  } catch (e) {
    message.error(t('editor.loadDraftError', { msg: e.message }))
  }
}

async function refreshDraftMeta() {
  if (!draftId.value) return
  try {
    const d = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}`)
    draft.value = d
    files.value = d.files || []
    references.value = d.references || []
  } catch (e) { /* ignore */ }
}

function confirmDiscard() {
  if (!dirty.value) return Promise.resolve(true)
  return new Promise(resolve => {
    dialog.warning({
      title: t('editor.discardTitle'),
      content: t('editor.discardConfirm'),
      positiveText: t('common.confirm'),
      negativeText: t('common.cancel'),
      onPositiveClick: () => resolve(true),
      onNegativeClick: () => resolve(false),
      onClose: () => resolve(false)
    })
  })
}

function openCreateModal() {
  createForm.value = { mode: 'blank', sourceId: null, name: '', language: 'zh-CN' }
  if (!libraryScenarios.value.length) {
    api('/api/scenarios').then(list => { libraryScenarios.value = (list || []).filter(s => s.playable !== false) }).catch(() => {})
  }
  createModal.value = true
}

async function submitCreate() {
  if (creating.value) return
  if (createForm.value.mode === 'copy' && !createForm.value.sourceId) {
    message.warning(t('editor.create.needSource'))
    return
  }
  creating.value = true
  try {
    const payload = { mode: createForm.value.mode, name: createForm.value.name, language: createForm.value.language }
    if (createForm.value.mode === 'copy') payload.sourceId = createForm.value.sourceId
    const d = await postJson('/api/editor/drafts', payload)
    createModal.value = false
    drafts.value = await api('/api/editor/drafts')
    await selectDraft(d.draftId, false)
    message.success(t('editor.create.created', { name: d.name }))
  } catch (e) {
    message.error(t('editor.create.failed', { msg: e.message }))
  } finally {
    creating.value = false
  }
}

function confirmDeleteDraft(targetId = draftId.value) {
  if (!targetId) return
  const target = drafts.value.find(d => d.draftId === targetId)
  const name = target?.name || draft.value?.name || targetId
  dialog.warning({
    title: t('editor.deleteDraftTitle'),
    content: t('editor.deleteDraftConfirm', { name }),
    positiveText: t('common.confirm'),
    negativeText: t('common.cancel'),
    onPositiveClick: async () => {
      try {
        const deletingActive = draftId.value === targetId
        if (deletingActive) {
          cancelAutoSave()
          closeStream()
        }
        await api(`/api/editor/drafts/${encodeURIComponent(targetId)}`, { method: 'DELETE' })
        if (deletingActive) {
          draftId.value = ''
          draft.value = null
          files.value = []
          references.value = []
          sessions.value = []
          session.value = null
          activeSessionId.value = ''
          selectedPath.value = ''
          fileContent.value = ''
          originalContent.value = ''
          validation.value = null
          lastSavedAt.value = null
          saveState.value = 'idle'
          localStorage.removeItem('wanxiang.editor.draftId')
        }
        await loadDrafts()
        message.success(t('editor.draftDeleted'))
      } catch (e) {
        message.error(e.message)
      }
    }
  })
}

async function publishDraftFromList(d) {
  if (!d?.draftId || publishing.value) return
  if (d.draftId !== draftId.value) {
    await selectDraft(d.draftId)
    if (draftId.value !== d.draftId) return
  }
  await openPublishModal()
}

// ---------------- 文件编辑 ----------------

async function loadFiles() {
  if (!draftId.value) return
  try {
    files.value = (await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/files`)) || []
  } catch (e) { /* ignore */ }
}

async function refreshFiles() {
  if (!draftId.value) return
  await refreshDraftMeta()
  await loadRevisions()
  if (selectedPath.value && !dirty.value) {
    await openFile(selectedPath.value, true)
  }
}

async function loadScaffoldRegionOptions() {
  scaffoldRegionOptions.value = []
  if (!draftId.value) return
  try {
    // 使用后端合并后的地区列表（world/world.json + world/regions/*.json），避免漏掉拆分文件里的地区
    const options = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/mentions`) || []
    scaffoldRegionOptions.value = options
      .filter(o => o && o.type === 'region' && o.id)
      .map(o => ({ label: o.label || o.id, value: o.id }))
  } catch (e) { /* world unreadable: leave empty */ }
}

async function confirmSplitWorld() {
  if (!draftId.value) return
  dialog.warning({
    title: t('editor.splitWorld.title'),
    content: t('editor.splitWorld.confirm'),
    positiveText: t('common.confirm'),
    negativeText: t('common.cancel'),
    onPositiveClick: async () => {
      try {
        if (dirty.value && selectedPath.value) {
          const ok = await saveFile(true)
          if (!ok) return
        }
        const r = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/split-world`, {})
        validation.value = null
        await Promise.all([refreshDraftMeta(), loadRevisions()])
        loadMentionOptions()
        if (r.count > 0) {
          message.success(t('editor.splitWorld.done', { count: r.count }))
          if (!selectedPath.value || selectedPath.value === 'world/world.json') {
            await openFile('world/world.json', true)
          }
        } else {
          message.info(t('editor.splitWorld.none'))
        }
      } catch (e) {
        message.error(t('editor.splitWorld.error', { msg: e.message }))
      }
    }
  })
}

async function openScaffold(kind) {
  if (dirty.value && selectedPath.value) {
    const ok = await saveFile(true)
    if (!ok) return
  }
  scaffoldKind.value = kind
  scaffoldForm.value = {
    id: '', name: '', role: '', description: '', commonKnowledge: '', secrets: '', parentId: null, regionId: null, currency: '', promptStage: '',
    control: 'AI', arcKind: 'SIDEQUEST', setStartArc: false, known: true
  }
  if (kind === 'region' || kind === 'character') await loadScaffoldRegionOptions()
  scaffoldModal.value = true
}

async function submitScaffold() {
  if (scaffoldSubmitting.value) return
  const name = scaffoldForm.value.name.trim()
  if (!name) {
    message.warning(t('editor.scaffold.needName'))
    return
  }
  scaffoldSubmitting.value = true
  try {
    const body = {
      kind: scaffoldKind.value,
      id: scaffoldForm.value.id.trim(),
      name,
      description: scaffoldForm.value.description
    }
    if (scaffoldKind.value === 'region' || scaffoldKind.value === 'faction' || scaffoldKind.value === 'template') {
      body.commonKnowledge = scaffoldForm.value.commonKnowledge
    }
    if (scaffoldKind.value === 'region') {
      body.parentId = scaffoldForm.value.parentId || ''
      body.currency = (scaffoldForm.value.currency || '').trim()
    }
    if (scaffoldKind.value === 'prompt') {
      body.promptStage = scaffoldForm.value.promptStage || ''
    }
    if (scaffoldKind.value === 'character') {
      body.role = scaffoldForm.value.role
      body.control = scaffoldForm.value.control
      body.known = scaffoldForm.value.known
      body.secrets = scaffoldForm.value.secrets
      body.regionId = scaffoldForm.value.regionId || ''
    } else if (scaffoldKind.value === 'arc') {
      body.arcKind = scaffoldForm.value.arcKind
      body.setStartArc = scaffoldForm.value.setStartArc
    }
    const r = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/scaffold`, body)
    scaffoldModal.value = false
    validation.value = null
    await refreshDraftMeta()
    await loadRevisions()
    loadMentionOptions()
    if (r.openFile) await openFile(r.openFile, true)
    message.success(t('editor.scaffold.created', {
      kind: t(`editor.scaffold.kinds.${r.kind}`), name: r.name, id: r.id
    }))
  } catch (e) {
    message.error(t('editor.scaffold.error', { msg: e.message }))
  } finally {
    scaffoldSubmitting.value = false
  }
}

async function openFile(path, silent = false) {
  if (!silent && path === selectedPath.value) return
  if (!silent && dirty.value && selectedPath.value) {
    const ok = await saveFile(true)
    if (!ok) return
  }
  cancelAutoSave()
  fileLoading.value = true
  try {
    const r = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/file?path=${encodeURIComponent(path)}`)
    expandAncestors(path)
    selectedPath.value = path
    fileContent.value = r.exists ? (r.content || '') : ''
    originalContent.value = fileContent.value
    fileExists.value = !!r.exists
    saveState.value = 'idle'
    lastSavedAt.value = null
  } catch (e) {
    message.error(t('editor.openFileError', { msg: e.message }))
  } finally {
    fileLoading.value = false
  }
}

async function saveFile(silent = false) {
  if (!draftId.value || !selectedPath.value) return true
  if (fileSaving.value) return false
  cancelAutoSave()
  fileSaving.value = true
  saveState.value = 'saving'
  const pathAtStart = selectedPath.value
  const draftAtStart = draftId.value
  const contentAtStart = fileContent.value
  try {
    const r = await postJson(`/api/editor/drafts/${encodeURIComponent(draftAtStart)}/file`, {
      path: pathAtStart,
      content: contentAtStart
    })
    if (draftId.value === draftAtStart && selectedPath.value === pathAtStart) {
      originalContent.value = contentAtStart
      fileExists.value = true
      lastSavedAt.value = new Date()
      saveState.value = 'saved'
    }
    if (!silent) message.success(t('editor.saved', { rev: r.revision }))
    await Promise.all([refreshDraftMeta(), loadRevisions()])
    if (draftId.value === draftAtStart) await validateDraft(true)
    if (dirty.value && selectedPath.value === pathAtStart) scheduleAutoSave()
    return true
  } catch (e) {
    saveState.value = 'error'
    message.error(t('editor.saveError', { msg: e.message }))
    return false
  } finally {
    fileSaving.value = false
  }
}

function scheduleAutoSave() {
  cancelAutoSave()
  if (!draftId.value || !selectedPath.value || !dirty.value) return
  autoSaveTimer = setTimeout(() => {
    autoSaveTimer = null
    if (dirty.value && !fileSaving.value && !fileLoading.value) saveFile(true)
  }, 1200)
}

function formatJson() {
  if (!selectedPath.value.endsWith('.json')) return
  try {
    fileContent.value = JSON.stringify(JSON.parse(fileContent.value), null, 2) + '\n'
  } catch (e) {
    message.error(t('editor.invalidJson', { msg: e.message }))
  }
}

function confirmDeleteFile(path) {
  if (!path) return
  dialog.warning({
    title: t('editor.deleteFileTitle'),
    content: t('editor.deleteFileConfirm', { path }),
    positiveText: t('common.confirm'),
    negativeText: t('common.cancel'),
    onPositiveClick: async () => {
      try {
        await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/file?path=${encodeURIComponent(path)}`, { method: 'DELETE' })
        message.success(t('editor.fileDeleted'))
        await Promise.all([refreshDraftMeta(), loadRevisions()])
        if (selectedPath.value === path) {
          cancelAutoSave()
          selectedPath.value = ''
          fileContent.value = ''
          originalContent.value = ''
          lastSavedAt.value = null
          saveState.value = 'idle'
        }
      } catch (e) { message.error(e.message) }
    }
  })
}

// ---------------- 校验 / 发布 / 试玩 ----------------

async function validateDraft(silent = false) {
  if (!draftId.value) return null
  validating.value = true
  try {
    const r = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/validate`, {})
    validation.value = r
    const item = drafts.value.find(d => d.draftId === draftId.value)
    if (item) item.lastValidation = { valid: r.valid, errorCount: r.errorCount, warningCount: r.warningCount, checkedAt: new Date().toISOString() }
    await refreshDraftMeta()
    if (!silent) {
      if (r.valid) message.success(t('editor.validateOk', { warnings: r.warningCount }))
      else message.error(t('editor.validateFailed', { errors: r.errorCount }))
    }
    return r
  } catch (e) {
    if (!silent) message.error(t('editor.validateError', { msg: e.message }))
    return null
  } finally {
    validating.value = false
  }
}

async function openPublishModal() {
  if (!draftId.value) return
  if (dirty.value && selectedPath.value) {
    const ok = await saveFile(true)
    if (!ok) return
  }
  const r = await validateDraft(true)
  if (!r) {
    message.error(t('editor.publishNeedValidation'))
    return
  }
  if (!r.valid) {
    message.error(t('editor.publishBlocked', { errors: r.errorCount }))
    return
  }
  publishForm.value = { name: draft.value?.name || '', id: '', keepDraft: false }
  publishModal.value = true
}

async function submitPublish() {
  if (publishing.value) return
  publishing.value = true
  try {
    const body = { name: publishForm.value.name, id: publishForm.value.id, keepDraft: !!publishForm.value.keepDraft }
    const r = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/publish`, body)
    publishModal.value = false
    published.value = r
    message.success(t('editor.published', { name: r.name, id: r.id }))
    if (r.draftDeleted) {
      cancelAutoSave()
      closeStream()
      draftId.value = ''
      localStorage.removeItem('wanxiang.editor.draftId')
      draft.value = null
      files.value = []
      references.value = []
      sessions.value = []
      session.value = null
      activeSessionId.value = ''
      selectedPath.value = ''
      fileContent.value = ''
      originalContent.value = ''
      validation.value = null
      revisions.value = { currentRevision: 0, revisions: [] }
      lastSavedAt.value = null
      saveState.value = 'idle'
      await loadDrafts()
    } else {
      await refreshDraftMeta()
      drafts.value = (await api('/api/editor/drafts')) || drafts.value
    }
  } catch (e) {
    message.error(t('editor.publishError', { msg: e.message }))
  } finally {
    publishing.value = false
  }
}

async function startPreview() {
  if (!draftId.value || previewing.value) return
  if (dirty.value && selectedPath.value) {
    const ok = await saveFile(true)
    if (!ok) return
  }
  previewing.value = true
  try {
    await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/preview`, {})
    emit('play')
  } catch (e) {
    message.error(t('editor.previewError', { msg: e.message }))
  } finally {
    previewing.value = false
  }
}

// ---------------- 修订快照 ----------------

async function loadRevisions() {
  if (!draftId.value) return
  try {
    revisions.value = (await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/revisions`)) || { currentRevision: 0, revisions: [] }
  } catch (e) { /* ignore */ }
}

async function openRevisionDiff(rev, from = null) {
  if (!draftId.value) return
  diffModal.value = true
  diffLoading.value = true
  diffError.value = ''
  diffData.value = null
  try {
    const qs = from != null ? `?from=${from}` : ''
    diffData.value = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/revisions/${rev}/diff${qs}`)
  } catch (e) {
    diffError.value = t('editor.diff.failed', { msg: e.message })
  } finally {
    diffLoading.value = false
  }
}

function restoreRevision(rev) {
  dialog.warning({
    title: t('editor.restoreTitle'),
    content: t('editor.restoreConfirm', { rev }),
    positiveText: t('common.confirm'),
    negativeText: t('common.cancel'),
    onPositiveClick: async () => {
      try {
        cancelAutoSave()
        await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/revisions/${rev}/restore`, {})
        const cur = selectedPath.value
        await refreshDraftMeta()
        await loadRevisions()
        validation.value = null
        if (cur) await openFile(cur, true)
        message.success(t('editor.restored', { rev }))
      } catch (e) { message.error(e.message) }
    }
  })
}

// ---------------- 参考资料 ----------------

function triggerRefUpload() {
  refInput.value?.click()
}

async function uploadReferenceFiles(fileList) {
  const list = Array.from(fileList || [])
  if (!list.length || !draftId.value) return
  refDrag.value = false
  refUploading.value = true
  let ok = 0
  const errors = []
  for (const file of list) {
    const fd = new FormData()
    fd.append('file', file)
    try {
      await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/references`, { method: 'POST', body: fd })
      ok++
    } catch (e) {
      errors.push(`${file.name}: ${e.message}`)
    }
  }
  refUploading.value = false
  if (ok) message.success(t('editor.refs.uploaded', { n: ok }))
  if (errors.length) message.error(errors.join('; '))
  await refreshDraftMeta()
}

function onRefInput(e) {
  uploadReferenceFiles(e.target.files)
  e.target.value = ''
}

function onRefDrop(e) {
  refDrag.value = false
  uploadReferenceFiles(e.dataTransfer?.files)
}

async function openReference(name) {
  try {
    const r = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/references/content?name=${encodeURIComponent(name)}`)
    refPreview.value = { open: true, name: r.name, content: r.content || '' }
  } catch (e) { message.error(e.message) }
}

function deleteReference(name) {
  dialog.warning({
    title: t('editor.refs.deleteTitle'),
    content: t('editor.refs.deleteConfirm', { name }),
    positiveText: t('common.confirm'),
    negativeText: t('common.cancel'),
    onPositiveClick: async () => {
      try {
        await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/references?name=${encodeURIComponent(name)}`, { method: 'DELETE' })
        refPreview.value.open = false
        await refreshDraftMeta()
        message.success(t('editor.refs.deleted'))
      } catch (e) { message.error(e.message) }
    }
  })
}

// ---------------- SillyTavern 互操作 ----------------

async function loadTavernCharacters() {
  if (!draftId.value) {
    tavernCharacters.value = []
    return
  }
  const paths = files.value
    .filter(f => /^characters\/[^/]+\/public\.json$/.test(f.path))
    .map(f => f.path)
  const list = []
  await Promise.all(paths.map(async path => {
    const id = path.split('/')[1]
    let name = id
    let control = ''
    try {
      const r = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/file?path=${encodeURIComponent(path)}`)
      if (r?.exists && r.content) {
        const obj = JSON.parse(r.content)
        name = obj.name || obj.publicName || id
        control = obj.control || ''
      }
    } catch (e) { /* ignore */ }
    list.push({ id, name, control })
  }))
  tavernCharacters.value = list.sort((a, b) => a.id.localeCompare(b.id))
}

async function openTavernModal() {
  tavernFile.value = null
  tavernControl.value = 'AI'
  tavernImportBook.value = true
  tavernRole.value = ''
  tavernModal.value = true
  await loadTavernCharacters()
  if (!tavernCharacterId.value || !tavernCharacterOptions.value.some(o => o.value === tavernCharacterId.value)) {
    tavernCharacterId.value = tavernCharacterOptions.value[0]?.value || ''
  }
}

function onTavernFileChange(e) {
  tavernFile.value = e.target.files?.[0] || null
}

async function importTavern() {
  if (tavernImporting.value || !draftId.value) return
  if (!tavernFile.value) {
    message.warning(t('editor.tavern.needFile'))
    return
  }
  if (dirty.value && selectedPath.value) {
    const ok = await saveFile(true)
    if (!ok) return
  }
  const fd = new FormData()
  fd.append('file', tavernFile.value)
  fd.append('control', tavernControl.value)
  fd.append('importBook', String(tavernImportBook.value))
  if (tavernRole.value.trim()) fd.append('role', tavernRole.value.trim())
  tavernImporting.value = true
  try {
    const r = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/tavern/import`, { method: 'POST', body: fd })
    await refreshDraftMeta()
    await loadRevisions()
    await loadTavernCharacters()
    validation.value = null
    if (r.openFile) await openFile(r.openFile, true)
    if (r.character && r.kind === 'both') {
      message.success(t('editor.tavern.importedBoth', { name: r.character.name, facts: r.factsAdded }))
    } else if (r.character) {
      message.success(t('editor.tavern.importedCharacter', { name: r.character.name, id: r.character.id, facts: r.factsAdded }))
    } else {
      message.success(t('editor.tavern.importedBook', { facts: r.factsAdded }))
    }
    if (Array.isArray(r.warnings) && r.warnings.length) message.info(r.warnings.join('; '))
    if (r.character?.id) tavernCharacterId.value = r.character.id
    tavernModal.value = false
  } catch (e) {
    message.error(t('editor.tavern.importFailed', { msg: e.message }))
  } finally {
    tavernImporting.value = false
  }
}

function downloadTavernWorldbook() {
  if (!draftId.value) return
  window.location.href = `/api/editor/drafts/${encodeURIComponent(draftId.value)}/tavern/export/worldbook`
}

function downloadTavernCard() {
  if (!draftId.value || !tavernCharacterId.value) return
  window.location.href = `/api/editor/drafts/${encodeURIComponent(draftId.value)}/characters/${encodeURIComponent(tavernCharacterId.value)}/tavern-card`
}



  return {
    drafts,
    libraryScenarios,
    draft,
    files,
    collapsedFolders,
    references,
    selectedPath,
    fileContent,
    originalContent,
    fileExists,
    fileLoading,
    fileSaving,
    saveState,
    lastSavedAt,
    autoSaveTimer,
    loading,
    validation,
    validating,
    publishing,
    previewing,
    revisions,
    published,
    helpModal,
    diffModal,
    diffLoading,
    diffError,
    diffData,
    scaffoldModal,
    scaffoldKind,
    scaffoldSubmitting,
    scaffoldForm,
    scaffoldRegionOptions,
    createModal,
    creating,
    createForm,
    publishModal,
    publishForm,
    refDrag,
    refInput,
    refUploading,
    refPreview,
    tavernModal,
    tavernFile,
    tavernControl,
    tavernImportBook,
    tavernRole,
    tavernImporting,
    tavernCharacterId,
    tavernCharacters,
    dirty,
    jsonSyntaxError,
    diffTitle,
    saveStatusText,
    currentRevision,
    errorCount,
    warningCount,
    hasErrors,
    countTreeFiles,
    sortTreeChildren,
    fileTree,
    fileTreeRows,
    toggleFolder,
    expandAncestors,
    createModeOptions,
    languageOptions,
    sourceOptions,
    scaffoldControlOptions,
    scaffoldArcKindOptions,
    scaffoldPromptStageOptions,
    tavernControlOptions,
    tavernCharacterOptions,
    fileHelp,
    selectedFileHelp,
    guideItems,
    agentStatusLabel,
    draftValidationLabel,
    cancelAutoSave,
    fmtTime,
    fmtBytes,
    prettyJson,
    toolArgsPreview,
    loadDrafts,
    selectDraft,
    refreshDraftMeta,
    confirmDiscard,
    openCreateModal,
    submitCreate,
    confirmDeleteDraft,
    publishDraftFromList,
    loadFiles,
    refreshFiles,
    loadScaffoldRegionOptions,
    confirmSplitWorld,
    openScaffold,
    submitScaffold,
    openFile,
    saveFile,
    scheduleAutoSave,
    formatJson,
    confirmDeleteFile,
    validateDraft,
    openPublishModal,
    submitPublish,
    startPreview,
    loadRevisions,
    openRevisionDiff,
    restoreRevision,
    triggerRefUpload,
    uploadReferenceFiles,
    onRefInput,
    onRefDrop,
    openReference,
    deleteReference,
    loadTavernCharacters,
    openTavernModal,
    onTavernFileChange,
    importTavern,
    downloadTavernWorldbook,
    downloadTavernCard,
  }
}
