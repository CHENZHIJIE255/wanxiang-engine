import { computed, watch } from 'vue'
import { api, postJson } from '../../api'
import {
  buildFileTree,
  buildFileTreeRows,
  fileHelp,
  formatTime,
  parseJsonSyntaxError
} from '../../utils/editorHelpers'

/** 编辑器文件区：文件树、打开/保存、自动保存、JSON 格式化与删除。 */
export function useEditorFiles({ draftId, state, hooks, t, message, dialog, locale }) {
  let autoSaveTimer = null

  const dirty = computed(() => state.fileContent.value !== state.originalContent.value)
  const jsonSyntaxError = computed(() => parseJsonSyntaxError(state.selectedPath.value, state.fileContent.value))
  const saveStatusText = computed(() => {
    if (!state.selectedPath.value) return ''
    if (state.fileSaving.value || state.saveState.value === 'saving') return t('editor.saving')
    if (dirty.value) return t('editor.unsaved')
    if (state.lastSavedAt.value) {
      return t('editor.savedAt', { time: formatTime(state.lastSavedAt.value.toISOString(), locale.value) })
    }
    return ''
  })
  const fileTree = computed(() => buildFileTree(state.files.value))
  const fileTreeRows = computed(() => buildFileTreeRows(fileTree.value, state.collapsedFolders.value))
  const selectedFileHelp = computed(() => fileHelp(state.selectedPath.value, t))

  watch(() => state.fileContent.value, () => {
    if (state.fileLoading.value || !state.selectedPath.value || !dirty.value) return
    state.saveState.value = 'dirty'
    scheduleAutoSave()
  })

  function toggleFolder(path) {
    state.collapsedFolders.value = {
      ...state.collapsedFolders.value,
      [path]: !state.collapsedFolders.value[path]
    }
  }

  function expandAncestors(path) {
    if (!path) return
    const parts = String(path).split('/')
    if (parts.length <= 1) return
    const next = { ...state.collapsedFolders.value }
    let cur = ''
    for (let i = 0; i < parts.length - 1; i++) {
      cur = cur ? `${cur}/${parts[i]}` : parts[i]
      if (next[cur]) delete next[cur]
    }
    state.collapsedFolders.value = next
  }

  function cancelAutoSave() {
    if (autoSaveTimer) {
      clearTimeout(autoSaveTimer)
      autoSaveTimer = null
    }
  }

  function resetFileState() {
    cancelAutoSave()
    state.selectedPath.value = ''
    state.fileContent.value = ''
    state.originalContent.value = ''
    state.fileExists.value = true
    state.fileLoading.value = false
    state.saveState.value = 'idle'
    state.lastSavedAt.value = null
  }

  async function loadFiles() {
    if (!draftId.value) return
    try {
      state.files.value = (await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/files`)) || []
    } catch (e) { /* ignore */ }
  }

  async function refreshFiles() {
    if (!draftId.value) return
    await hooks.refreshDraftMeta()
    await hooks.loadRevisions()
    if (state.selectedPath.value && !dirty.value) {
      await openFile(state.selectedPath.value, true)
    }
  }

  async function openFile(path, silent = false) {
    if (!silent && path === state.selectedPath.value) return
    if (!silent && dirty.value && state.selectedPath.value) {
      const ok = await saveFile(true)
      if (!ok) return
    }
    cancelAutoSave()
    state.fileLoading.value = true
    try {
      const r = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/file?path=${encodeURIComponent(path)}`)
      expandAncestors(path)
      state.selectedPath.value = path
      state.fileContent.value = r.exists ? (r.content || '') : ''
      state.originalContent.value = state.fileContent.value
      state.fileExists.value = !!r.exists
      state.saveState.value = 'idle'
      state.lastSavedAt.value = null
    } catch (e) {
      message.error(t('editor.openFileError', { msg: e.message }))
    } finally {
      state.fileLoading.value = false
    }
  }

  async function saveFile(silent = false) {
    if (!draftId.value || !state.selectedPath.value) return true
    if (state.fileSaving.value) return false
    cancelAutoSave()
    state.fileSaving.value = true
    state.saveState.value = 'saving'
    const pathAtStart = state.selectedPath.value
    const draftAtStart = draftId.value
    const contentAtStart = state.fileContent.value
    try {
      const r = await postJson(`/api/editor/drafts/${encodeURIComponent(draftAtStart)}/file`, {
        path: pathAtStart,
        content: contentAtStart
      })
      if (draftId.value === draftAtStart && state.selectedPath.value === pathAtStart) {
        state.originalContent.value = contentAtStart
        state.fileExists.value = true
        state.lastSavedAt.value = new Date()
        state.saveState.value = 'saved'
      }
      if (!silent) message.success(t('editor.saved', { rev: r.revision }))
      await Promise.all([hooks.refreshDraftMeta(), hooks.loadRevisions()])
      if (draftId.value === draftAtStart) await hooks.validateDraft(true)
      if (dirty.value && state.selectedPath.value === pathAtStart) scheduleAutoSave()
      return true
    } catch (e) {
      state.saveState.value = 'error'
      message.error(t('editor.saveError', { msg: e.message }))
      return false
    } finally {
      state.fileSaving.value = false
    }
  }

  function scheduleAutoSave() {
    cancelAutoSave()
    if (!draftId.value || !state.selectedPath.value || !dirty.value) return
    autoSaveTimer = setTimeout(() => {
      autoSaveTimer = null
      if (dirty.value && !state.fileSaving.value && !state.fileLoading.value) saveFile(true)
    }, 1200)
  }

  function formatJson() {
    if (!state.selectedPath.value.endsWith('.json')) return
    try {
      state.fileContent.value = JSON.stringify(JSON.parse(state.fileContent.value), null, 2) + '\n'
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
          await Promise.all([hooks.refreshDraftMeta(), hooks.loadRevisions()])
          if (state.selectedPath.value === path) {
            cancelAutoSave()
            state.selectedPath.value = ''
            state.fileContent.value = ''
            state.originalContent.value = ''
            state.lastSavedAt.value = null
            state.saveState.value = 'idle'
          }
        } catch (e) { message.error(e.message) }
      }
    })
  }

  return {
    dirty,
    jsonSyntaxError,
    saveStatusText,
    fileTree,
    fileTreeRows,
    selectedFileHelp,
    toggleFolder,
    expandAncestors,
    cancelAutoSave,
    resetFileState,
    loadFiles,
    refreshFiles,
    openFile,
    saveFile,
    scheduleAutoSave,
    formatJson,
    confirmDeleteFile
  }
}
