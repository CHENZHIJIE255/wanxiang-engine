import { api } from '../../api'

/** 编辑器参考资料区：上传、预览与删除。 */
export function useEditorReferences({ draftId, state, hooks, t, message, dialog }) {
  async function uploadReferenceFiles(fileList) {
    const list = Array.from(fileList || [])
    if (!list.length || !draftId.value) return
    state.refUploading.value = true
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
    state.refUploading.value = false
    if (ok) message.success(t('editor.refs.uploaded', { n: ok }))
    if (errors.length) message.error(errors.join('; '))
    await hooks.refreshDraftMeta()
  }

  async function openReference(name) {
    try {
      const r = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/references/content?name=${encodeURIComponent(name)}`)
      state.refPreview.value = { open: true, name: r.name, content: r.content || '' }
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
          state.refPreview.value.open = false
          await hooks.refreshDraftMeta()
          message.success(t('editor.refs.deleted'))
        } catch (e) { message.error(e.message) }
      }
    })
  }

  return { uploadReferenceFiles, openReference, deleteReference }
}
