import { computed } from 'vue'
import { api, postJson } from '../../api'

/** 编辑器修订区：修订列表、差异对比与恢复历史版本。 */
export function useEditorRevisions({ draftId, state, hooks, t, message, dialog }) {
  const diffTitle = computed(() => {
    const d = state.diffData.value
    if (!d) return t('editor.diff.title')
    const prev = d.previousRevision == null ? '∅' : `r${d.previousRevision}`
    return t('editor.diff.titleRange', { prev, rev: `r${d.revision}` })
  })
  const currentRevision = computed(() => state.revisions.value?.currentRevision ?? state.draft.value?.revision ?? 0)

  async function loadRevisions() {
    if (!draftId.value) return
    try {
      state.revisions.value = (await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/revisions`)) || { currentRevision: 0, revisions: [] }
    } catch (e) { /* ignore */ }
  }

  async function openRevisionDiff(rev, from = null) {
    if (!draftId.value) return
    state.diffModal.value = true
    state.diffLoading.value = true
    state.diffError.value = ''
    state.diffData.value = null
    try {
      const qs = from != null ? `?from=${from}` : ''
      state.diffData.value = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/revisions/${rev}/diff${qs}`)
    } catch (e) {
      state.diffError.value = t('editor.diff.failed', { msg: e.message })
    } finally {
      state.diffLoading.value = false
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
          hooks.cancelAutoSave()
          await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/revisions/${rev}/restore`, {})
          const cur = state.selectedPath.value
          await hooks.refreshDraftMeta()
          await loadRevisions()
          state.validation.value = null
          if (cur) await hooks.openFile(cur, true)
          message.success(t('editor.restored', { rev }))
        } catch (e) { message.error(e.message) }
      }
    })
  }

  return { diffTitle, currentRevision, loadRevisions, openRevisionDiff, restoreRevision }
}
