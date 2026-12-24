import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useMessage, useDialog } from 'naive-ui'
import { useEditorDrafts } from './editor/useEditorDrafts'
import { useEditorFiles } from './editor/useEditorFiles'
import { useEditorRevisions } from './editor/useEditorRevisions'
import { useEditorReferences } from './editor/useEditorReferences'
import { useEditorScaffold } from './editor/useEditorScaffold'
import { useEditorTavern } from './editor/useEditorTavern'

/**
 * 编辑器工作区编排：按草稿/文件/修订/参考资料/脚手架/SillyTavern 拆分子 composable，
 * 共享状态在 state 中声明，跨区动作通过 hooks 延迟绑定，保持 EditorView 绑定接口稳定。
 */
export function useEditorWorkspace({ emit, draftId, agent }) {
  const { t, locale } = useI18n()
  const message = useMessage()
  const dialog = useDialog()

  const state = {
    drafts: ref([]),
    libraryScenarios: ref([]),
    draft: ref(null),
    files: ref([]),
    collapsedFolders: ref({}),
    references: ref([]),
    selectedPath: ref(''),
    fileContent: ref(''),
    originalContent: ref(''),
    fileExists: ref(true),
    fileLoading: ref(false),
    fileSaving: ref(false),
    saveState: ref('idle'),
    lastSavedAt: ref(null),
    loading: ref(false),
    validation: ref(null),
    validating: ref(false),
    publishing: ref(false),
    previewing: ref(false),
    revisions: ref({ currentRevision: 0, revisions: [] }),
    published: ref(null),
    helpModal: ref(false),
    diffModal: ref(false),
    diffLoading: ref(false),
    diffError: ref(''),
    diffData: ref(null),
    scaffoldModal: ref(false),
    scaffoldKind: ref('region'),
    scaffoldSubmitting: ref(false),
    scaffoldForm: ref({
      id: '', name: '', role: '', description: '', commonKnowledge: '', secrets: '',
      parentId: null, regionId: null, currency: '', promptStage: '',
      control: 'AI', arcKind: 'SIDEQUEST', setStartArc: false, known: true
    }),
    scaffoldRegionOptions: ref([]),
    createModal: ref(false),
    creating: ref(false),
    createForm: ref({ mode: 'blank', sourceId: null, name: '', language: 'zh-CN' }),
    publishModal: ref(false),
    publishForm: ref({ name: '', id: '', keepDraft: false }),
    refUploading: ref(false),
    refPreview: ref({ open: false, name: '', content: '' }),
    tavernModal: ref(false),
    tavernFile: ref(null),
    tavernControl: ref('AI'),
    tavernImportBook: ref(true),
    tavernRole: ref(''),
    tavernImporting: ref(false),
    tavernCharacterId: ref(''),
    tavernCharacters: ref([])
  }

  const hooks = {}

  const files = useEditorFiles({ draftId, state, hooks, t, message, dialog, locale })
  state.dirty = files.dirty
  const revisions = useEditorRevisions({ draftId, state, hooks, t, message, dialog })
  const references = useEditorReferences({ draftId, state, hooks, t, message, dialog })
  const scaffold = useEditorScaffold({ draftId, state, hooks, t, message, dialog })
  const tavern = useEditorTavern({ draftId, state, hooks, t, message })
  const drafts = useEditorDrafts({ draftId, state, hooks, t, message, dialog, emit, agent })

  Object.assign(hooks, {
    refreshDraftMeta: drafts.refreshDraftMeta,
    loadRevisions: revisions.loadRevisions,
    openFile: files.openFile,
    saveFile: files.saveFile,
    cancelAutoSave: files.cancelAutoSave,
    validateDraft: drafts.validateDraft,
    loadMentionOptions: agent.loadMentionOptions,
    closeStream: agent.closeStream,
    resetSessionSignature: agent.resetSessionSignature,
    loadSessions: agent.loadSessions
  })

  return {
    ...state,
    ...files,
    ...revisions,
    ...references,
    ...scaffold,
    ...tavern,
    ...drafts
  }
}
