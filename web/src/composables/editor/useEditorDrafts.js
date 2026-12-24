import { computed } from 'vue'
import { api, postJson } from '../../api'

/** 编辑器草稿区：草稿列表/新建/删除、校验、发布与草稿试玩。 */
export function useEditorDrafts({ draftId, state, hooks, t, message, dialog, emit, agent, locale }) {
  const errorCount = computed(() => state.validation.value?.errorCount ?? state.draft.value?.lastValidation?.errorCount ?? 0)
  const warningCount = computed(() => state.validation.value?.warningCount ?? state.draft.value?.lastValidation?.warningCount ?? 0)
  const hasErrors = computed(() => errorCount.value > 0)

  async function loadDrafts() {
    state.loading.value = true
    try {
      state.drafts.value = (await api('/api/editor/drafts')) || []
      if (draftId.value && state.drafts.value.some(d => d.draftId === draftId.value)) {
        await selectDraft(draftId.value, false)
      } else if (state.drafts.value.length) {
        await selectDraft(state.drafts.value[0].draftId, false)
      } else {
        state.draft.value = null
        draftId.value = ''
        state.files.value = []
        state.references.value = []
        agent.sessions.value = []
        agent.session.value = null
        state.validation.value = null
        agent.closeStream()
      }
    } catch (e) {
      message.error(t('common.loadFailed', { msg: e.message }))
    } finally {
      state.loading.value = false
    }
  }

  async function selectDraft(id, autoOpen = true) {
    if (!id) return
    if (autoOpen && state.dirty.value && state.selectedPath.value && id !== draftId.value) {
      const ok = await hooks.saveFile(true)
      if (!ok) return
    }
    hooks.cancelAutoSave()
    draftId.value = id
    localStorage.setItem('wanxiang.editor.draftId', id)
    state.lastSavedAt.value = null
    state.saveState.value = 'idle'
    agent.closeStream()
    state.selectedPath.value = ''
    state.fileContent.value = ''
    state.originalContent.value = ''
    state.collapsedFolders.value = {}
    state.validation.value = null
    agent.activeSessionId.value = ''
    agent.session.value = null
    agent.resetSessionSignature()
    try {
      const d = await api(`/api/editor/drafts/${encodeURIComponent(id)}`)
      state.draft.value = d
      state.files.value = d.files || []
      state.references.value = d.references || []
      if (d.lastValidation) state.validation.value = null
      await Promise.all([hooks.loadRevisions(), agent.loadSessions()])
      agent.loadMentionOptions()
      agent.pendingMentions.value = []
      agent.mentionMenuOpen.value = false
      agent.mentionMenuForced.value = false
      const preferred = state.files.value.find(f => f.path === 'scenario.json') || state.files.value[0]
      if (preferred) await hooks.openFile(preferred.path, true)
    } catch (e) {
      message.error(t('editor.loadDraftError', { msg: e.message }))
    }
  }

  async function refreshDraftMeta() {
    if (!draftId.value) return
    try {
      const d = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}`)
      state.draft.value = d
      state.files.value = d.files || []
      state.references.value = d.references || []
    } catch (e) { /* ignore */ }
  }

  function confirmDiscard() {
    if (!state.dirty.value) return Promise.resolve(true)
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
    const defaultLanguage = locale?.value === 'en' ? 'en' : 'zh-CN'
    state.createForm.value = { mode: 'blank', sourceId: null, name: '', language: defaultLanguage }
    if (!state.libraryScenarios.value.length) {
      api('/api/scenarios').then(list => { state.libraryScenarios.value = (list || []).filter(s => s.playable !== false) }).catch(() => {})
    }
    state.createModal.value = true
  }

  async function submitCreate() {
    if (state.creating.value) return
    if (state.createForm.value.mode === 'copy' && !state.createForm.value.sourceId) {
      message.warning(t('editor.create.needSource'))
      return
    }
    state.creating.value = true
    try {
      const payload = {
        mode: state.createForm.value.mode,
        name: state.createForm.value.name,
        language: state.createForm.value.language
      }
      if (state.createForm.value.mode === 'copy') payload.sourceId = state.createForm.value.sourceId
      const d = await postJson('/api/editor/drafts', payload)
      state.createModal.value = false
      state.drafts.value = await api('/api/editor/drafts')
      await selectDraft(d.draftId, false)
      message.success(t('editor.create.created', { name: d.name }))
    } catch (e) {
      message.error(t('editor.create.failed', { msg: e.message }))
    } finally {
      state.creating.value = false
    }
  }

  function confirmDeleteDraft(targetId = draftId.value) {
    if (!targetId) return
    const target = state.drafts.value.find(d => d.draftId === targetId)
    const name = target?.name || state.draft.value?.name || targetId
    dialog.warning({
      title: t('editor.deleteDraftTitle'),
      content: t('editor.deleteDraftConfirm', { name }),
      positiveText: t('common.confirm'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          const deletingActive = draftId.value === targetId
          if (deletingActive) {
            hooks.cancelAutoSave()
            agent.closeStream()
          }
          await api(`/api/editor/drafts/${encodeURIComponent(targetId)}`, { method: 'DELETE' })
          if (deletingActive) {
            draftId.value = ''
            state.draft.value = null
            state.files.value = []
            state.references.value = []
            agent.sessions.value = []
            agent.session.value = null
            agent.activeSessionId.value = ''
            state.selectedPath.value = ''
            state.fileContent.value = ''
            state.originalContent.value = ''
            state.validation.value = null
            state.lastSavedAt.value = null
            state.saveState.value = 'idle'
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
    if (!d?.draftId || state.publishing.value) return
    if (d.draftId !== draftId.value) {
      await selectDraft(d.draftId)
      if (draftId.value !== d.draftId) return
    }
    await openPublishModal()
  }

  async function validateDraft(silent = false) {
    if (!draftId.value) return null
    state.validating.value = true
    try {
      const r = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/validate`, {})
      state.validation.value = r
      const item = state.drafts.value.find(d => d.draftId === draftId.value)
      if (item) {
        item.lastValidation = {
          valid: r.valid,
          errorCount: r.errorCount,
          warningCount: r.warningCount,
          checkedAt: new Date().toISOString()
        }
      }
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
      state.validating.value = false
    }
  }

  async function openPublishModal() {
    if (!draftId.value) return
    if (state.dirty.value && state.selectedPath.value) {
      const ok = await hooks.saveFile(true)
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
    state.publishForm.value = { name: state.draft.value?.name || '', id: '', keepDraft: false }
    state.publishModal.value = true
  }

  async function submitPublish() {
    if (state.publishing.value) return
    state.publishing.value = true
    try {
      const body = {
        name: state.publishForm.value.name,
        id: state.publishForm.value.id,
        keepDraft: !!state.publishForm.value.keepDraft
      }
      const r = await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/publish`, body)
      state.publishModal.value = false
      state.published.value = r
      message.success(t('editor.published', { name: r.name, id: r.id }))
      if (r.draftDeleted) {
        hooks.cancelAutoSave()
        agent.closeStream()
        draftId.value = ''
        localStorage.removeItem('wanxiang.editor.draftId')
        state.draft.value = null
        state.files.value = []
        state.references.value = []
        agent.sessions.value = []
        agent.session.value = null
        agent.activeSessionId.value = ''
        state.selectedPath.value = ''
        state.fileContent.value = ''
        state.originalContent.value = ''
        state.validation.value = null
        state.revisions.value = { currentRevision: 0, revisions: [] }
        state.lastSavedAt.value = null
        state.saveState.value = 'idle'
        await loadDrafts()
      } else {
        await refreshDraftMeta()
        state.drafts.value = (await api('/api/editor/drafts')) || state.drafts.value
      }
    } catch (e) {
      message.error(t('editor.publishError', { msg: e.message }))
    } finally {
      state.publishing.value = false
    }
  }

  async function startPreview() {
    if (!draftId.value || state.previewing.value) return
    if (state.dirty.value && state.selectedPath.value) {
      const ok = await hooks.saveFile(true)
      if (!ok) return
    }
    state.previewing.value = true
    try {
      await postJson(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/preview`, {})
      emit('play')
    } catch (e) {
      message.error(t('editor.previewError', { msg: e.message }))
    } finally {
      state.previewing.value = false
    }
  }

  return {
    errorCount,
    warningCount,
    hasErrors,
    loadDrafts,
    selectDraft,
    refreshDraftMeta,
    confirmDiscard,
    openCreateModal,
    submitCreate,
    confirmDeleteDraft,
    publishDraftFromList,
    validateDraft,
    openPublishModal,
    submitPublish,
    startPreview
  }
}
