import { api } from '../../api'

/** 编辑器 SillyTavern 互操作区：角色卡/世界书导入导出。 */
export function useEditorTavern({ draftId, state, hooks, t, message }) {
  async function loadTavernCharacters() {
    if (!draftId.value) {
      state.tavernCharacters.value = []
      return
    }
    const paths = state.files.value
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
    state.tavernCharacters.value = list.sort((a, b) => a.id.localeCompare(b.id))
  }

  function tavernCharacterOptions() {
    return state.tavernCharacters.value.map(c => ({ label: `${c.name || c.id} (${c.id})`, value: c.id }))
  }

  async function openTavernModal() {
    state.tavernFile.value = null
    state.tavernControl.value = 'AI'
    state.tavernImportBook.value = true
    state.tavernRole.value = ''
    state.tavernModal.value = true
    await loadTavernCharacters()
    const options = tavernCharacterOptions()
    if (!state.tavernCharacterId.value || !options.some(o => o.value === state.tavernCharacterId.value)) {
      state.tavernCharacterId.value = options[0]?.value || ''
    }
  }

  function onTavernFileChange(e) {
    state.tavernFile.value = e.target.files?.[0] || null
  }

  async function importTavern() {
    if (state.tavernImporting.value || !draftId.value) return
    if (!state.tavernFile.value) {
      message.warning(t('editor.tavern.needFile'))
      return
    }
    if (state.dirty.value && state.selectedPath.value) {
      const ok = await hooks.saveFile(true)
      if (!ok) return
    }
    const fd = new FormData()
    fd.append('file', state.tavernFile.value)
    fd.append('control', state.tavernControl.value)
    fd.append('importBook', String(state.tavernImportBook.value))
    if (state.tavernRole.value.trim()) fd.append('role', state.tavernRole.value.trim())
    state.tavernImporting.value = true
    try {
      const r = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/tavern/import`, { method: 'POST', body: fd })
      await hooks.refreshDraftMeta()
      await hooks.loadRevisions()
      await loadTavernCharacters()
      state.validation.value = null
      if (r.openFile) await hooks.openFile(r.openFile, true)
      if (r.character && r.kind === 'both') {
        message.success(t('editor.tavern.importedBoth', { name: r.character.name, facts: r.factsAdded }))
      } else if (r.character) {
        message.success(t('editor.tavern.importedCharacter', { name: r.character.name, id: r.character.id, facts: r.factsAdded }))
      } else {
        message.success(t('editor.tavern.importedBook', { facts: r.factsAdded }))
      }
      if (Array.isArray(r.warnings) && r.warnings.length) message.info(r.warnings.join('; '))
      if (r.character?.id) state.tavernCharacterId.value = r.character.id
      state.tavernModal.value = false
    } catch (e) {
      message.error(t('editor.tavern.importFailed', { msg: e.message }))
    } finally {
      state.tavernImporting.value = false
    }
  }

  function downloadTavernWorldbook() {
    if (!draftId.value) return
    window.location.href = `/api/editor/drafts/${encodeURIComponent(draftId.value)}/tavern/export/worldbook`
  }

  function downloadTavernCard() {
    if (!draftId.value || !state.tavernCharacterId.value) return
    window.location.href = `/api/editor/drafts/${encodeURIComponent(draftId.value)}/characters/${encodeURIComponent(state.tavernCharacterId.value)}/tavern-card`
  }

  return {
    loadTavernCharacters,
    tavernCharacterOptions,
    openTavernModal,
    onTavernFileChange,
    importTavern,
    downloadTavernWorldbook,
    downloadTavernCard
  }
}
