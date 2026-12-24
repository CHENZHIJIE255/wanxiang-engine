import { api, postJson } from '../../api'

function emptyScaffoldForm() {
  return {
    id: '', name: '', role: '', description: '', commonKnowledge: '', secrets: '',
    parentId: null, regionId: null, currency: '', promptStage: '',
    control: 'AI', arcKind: 'SIDEQUEST', setStartArc: false, known: true
  }
}

/** 编辑器脚手架区：地区/派系/物品/模板/提示词/角色/支线表单与 world.json 拆分。 */
export function useEditorScaffold({ draftId, state, hooks, t, message, dialog }) {
  async function loadScaffoldRegionOptions() {
    state.scaffoldRegionOptions.value = []
    if (!draftId.value) return
    try {
      // 使用后端合并后的地区列表（world/world.json + world/regions/*.json），避免漏掉拆分文件里的地区
      const options = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/mentions`) || []
      state.scaffoldRegionOptions.value = options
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
          if (state.dirty.value && state.selectedPath.value) {
            const ok = await hooks.saveFile(true)
            if (!ok) return
          }
          const r = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/split-world`, {})
          state.validation.value = null
          await Promise.all([hooks.refreshDraftMeta(), hooks.loadRevisions()])
          hooks.loadMentionOptions()
          if (r.count > 0) {
            message.success(t('editor.splitWorld.done', { count: r.count }))
            if (!state.selectedPath.value || state.selectedPath.value === 'world/world.json') {
              await hooks.openFile('world/world.json', true)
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
    if (state.dirty.value && state.selectedPath.value) {
      const ok = await hooks.saveFile(true)
      if (!ok) return
    }
    state.scaffoldKind.value = kind
    state.scaffoldForm.value = emptyScaffoldForm()
    if (kind === 'region' || kind === 'character') await loadScaffoldRegionOptions()
    state.scaffoldModal.value = true
  }

  async function submitScaffold() {
    if (state.scaffoldSubmitting.value) return
    const name = state.scaffoldForm.value.name.trim()
    if (!name) {
      message.warning(t('editor.scaffold.needName'))
      return
    }
    state.scaffoldSubmitting.value = true
    try {
      const body = {
        kind: state.scaffoldKind.value,
        id: state.scaffoldForm.value.id.trim(),
        name,
        description: state.scaffoldForm.value.description
      }
      if (state.scaffoldKind.value === 'region' || state.scaffoldKind.value === 'faction' || state.scaffoldKind.value === 'template') {
        body.commonKnowledge = state.scaffoldForm.value.commonKnowledge
      }
      if (state.scaffoldKind.value === 'region') {
        body.parentId = state.scaffoldForm.value.parentId || ''
        body.currency = (state.scaffoldForm.value.currency || '').trim()
      }
      if (state.scaffoldKind.value === 'prompt') {
        body.promptStage = state.scaffoldForm.value.promptStage || ''
      }
      if (state.scaffoldKind.value === 'character') {
        body.role = state.scaffoldForm.value.role
        body.control = state.scaffoldForm.value.control
        body.known = state.scaffoldForm.value.known
        body.secrets = state.scaffoldForm.value.secrets
        body.regionId = state.scaffoldForm.value.regionId || ''
      } else if (state.scaffoldKind.value === 'arc') {
        body.arcKind = state.scaffoldForm.value.arcKind
        body.setStartArc = state.scaffoldForm.value.setStartArc
      }
      const r = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/scaffold`, body)
      state.scaffoldModal.value = false
      state.validation.value = null
      await hooks.refreshDraftMeta()
      await hooks.loadRevisions()
      hooks.loadMentionOptions()
      if (r.openFile) await hooks.openFile(r.openFile, true)
      message.success(t('editor.scaffold.created', {
        kind: t(`editor.scaffold.kinds.${r.kind}`), name: r.name, id: r.id
      }))
    } catch (e) {
      message.error(t('editor.scaffold.error', { msg: e.message }))
    } finally {
      state.scaffoldSubmitting.value = false
    }
  }

  return { loadScaffoldRegionOptions, confirmSplitWorld, openScaffold, submitScaffold }
}
