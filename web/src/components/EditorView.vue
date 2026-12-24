<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { NButton, NAlert } from 'naive-ui'
import { Plus, BookOpen } from 'lucide-vue-next'
import { api } from '../api'
import { useEditorAgent } from '../composables/useEditorAgent'
import { useEditorWorkspace } from '../composables/useEditorWorkspace'
import { buildGuideItems } from '../utils/editorHelpers'
import EditorTopbar from './editor/EditorTopbar.vue'
import EditorSidebar from './editor/EditorSidebar.vue'
import EditorMainPane from './editor/EditorMainPane.vue'
import EditorChatPanel from './editor/EditorChatPanel.vue'
import EditorGuideModal from './editor/EditorGuideModal.vue'
import EditorDiffModal from './editor/EditorDiffModal.vue'
import EditorScaffoldModal from './editor/EditorScaffoldModal.vue'
import EditorCreateDraftModal from './editor/EditorCreateDraftModal.vue'
import EditorPublishModal from './editor/EditorPublishModal.vue'
import EditorTavernModal from './editor/EditorTavernModal.vue'
import EditorReferencePreviewModal from './editor/EditorReferencePreviewModal.vue'

const emit = defineEmits(['portal', 'play'])
const { t, locale } = useI18n()
const draftId = ref(localStorage.getItem('wanxiang.editor.draftId') || '')

const agent = useEditorAgent({ draftId, refreshAfterAgentChange })
const {
  sessions, activeSessionId, session, chatInput, sending, pendingMentions, mentionMenuOpen,
  mentionQuery, expandedTools, isRunning, filteredMentions, awaitingStageConfirm,
  closeStream, mentionLabelFor, toggleMentionMenu, closeMentionMenu, selectMention,
  removeMention, selectSession, createSession, deleteSession, sendChat, cancelChat,
  retryChat, useQuickPrompt, answerAsk, confirmNextStage, toggleTool,
} = agent

const {
  drafts, libraryScenarios, draft, files, references, selectedPath, fileContent, originalContent,
  fileExists, fileLoading, fileSaving, saveState, loading, validation, validating, publishing,
  previewing, revisions, published, helpModal, diffModal, diffLoading, diffError, diffData,
  scaffoldModal, scaffoldKind, scaffoldSubmitting, scaffoldForm, scaffoldRegionOptions,
  createModal, creating, createForm, publishModal, publishForm, refUploading, refPreview,
  tavernModal, tavernFile, tavernControl, tavernImportBook, tavernRole, tavernImporting,
  tavernCharacterId, tavernCharacters, dirty, jsonSyntaxError, diffTitle, saveStatusText,
  currentRevision, errorCount, warningCount, hasErrors, fileTreeRows,
  loadDrafts, selectDraft, refreshDraftMeta, openCreateModal, submitCreate, confirmDeleteDraft,
  publishDraftFromList, refreshFiles, loadRevisions, confirmSplitWorld, openScaffold,
  submitScaffold, openFile, saveFile, scheduleAutoSave, cancelAutoSave, formatJson,
  confirmDeleteFile, validateDraft, openPublishModal, submitPublish, startPreview,
  openRevisionDiff, restoreRevision, uploadReferenceFiles, openReference, deleteReference,
  openTavernModal, onTavernFileChange, importTavern, downloadTavernWorldbook, downloadTavernCard,
  toggleFolder,
} = useEditorWorkspace({ emit, draftId, agent })

const guideItems = computed(() => buildGuideItems(t))

async function refreshAfterAgentChange() {
  if (!draftId.value) return
  await refreshDraftMeta()
  await loadRevisions()
  if (selectedPath.value && !dirty.value) {
    try {
      const r = await api(`/api/editor/drafts/${encodeURIComponent(draftId.value)}/file?path=${encodeURIComponent(selectedPath.value)}`)
      if (r.exists) {
        fileContent.value = r.content || ''
        originalContent.value = fileContent.value
        fileExists.value = true
      }
    } catch (e) { /* ignore */ }
  }
}

function onKeydown(e) {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
    e.preventDefault()
    if (selectedPath.value && dirty.value) saveFile()
  }
}

function onBeforeUnload(e) {
  if (dirty.value && selectedPath.value) {
    e.preventDefault()
    e.returnValue = ''
  }
}

watch(locale, () => {
  document.title = t('editor.title')
})

onMounted(async () => {
  document.title = t('editor.title')
  window.addEventListener('keydown', onKeydown)
  window.addEventListener('beforeunload', onBeforeUnload)
  api('/api/scenarios').then(list => { libraryScenarios.value = (list || []).filter(s => s.playable !== false) }).catch(() => {})
  await loadDrafts()
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  window.removeEventListener('beforeunload', onBeforeUnload)
  if (dirty.value && selectedPath.value) saveFile(true)
  else cancelAutoSave()
  closeStream()
})
</script>

<template>
  <div class="editor-screen">
    <EditorTopbar
      :draft="draft"
      :drafts="drafts"
      :draft-id="draftId"
      :current-revision="currentRevision"
      :validating="validating"
      :previewing="previewing"
      :publishing="publishing"
      @portal="emit('portal')"
      @select-draft="selectDraft"
      @refresh-drafts="loadDrafts"
      @new-draft="openCreateModal"
      @validate="validateDraft(false)"
      @preview="startPreview"
      @publish="openPublishModal"
      @delete-draft="confirmDeleteDraft"
    />

    <div v-if="published" class="published-banner">
      <NAlert type="success" closable @close="published = null">
        {{ t(published.draftDeleted ? 'editor.publishedDeletedAlert' : 'editor.publishedAlert', { name: published.name, id: published.id }) }}
        <NButton size="tiny" secondary style="margin-left: 8px" @click="emit('portal')">{{ t('editor.goPortal') }}</NButton>
      </NAlert>
    </div>

    <div v-if="!draft && !loading" class="editor-empty">
      <div class="empty-icon"><BookOpen :size="36" /></div>
      <h3>{{ t('editor.emptyTitle') }}</h3>
      <p>{{ t('editor.emptyDesc') }}</p>
      <NButton type="primary" @click="openCreateModal">
        <template #icon><Plus :size="15" /></template>
        {{ t('editor.newDraft') }}
      </NButton>
    </div>

    <div v-else class="editor-body">
      <div class="editor-grid">
        <EditorSidebar
          :drafts="drafts"
          :draft-id="draftId"
          :files="files"
          :file-tree-rows="fileTreeRows"
          :selected-path="selectedPath"
          :references="references"
          :ref-uploading="refUploading"
          :revisions="revisions"
          :current-revision="currentRevision"
          @select-draft="selectDraft"
          @publish-draft="publishDraftFromList"
          @delete-draft="confirmDeleteDraft"
          @new-draft="openCreateModal"
          @refresh-files="refreshFiles"
          @open-scaffold="openScaffold"
          @split-world="confirmSplitWorld"
          @open-tavern="openTavernModal"
          @toggle-folder="toggleFolder"
          @open-file="openFile"
          @upload-references="uploadReferenceFiles"
          @open-reference="openReference"
          @delete-reference="deleteReference"
          @open-revision-diff="openRevisionDiff"
          @restore-revision="restoreRevision"
        />

        <EditorMainPane
          :selected-path="selectedPath"
          :save-status-text="saveStatusText"
          :dirty="dirty"
          :save-state="saveState"
          :file-saving="fileSaving"
          :file-loading="fileLoading"
          :json-syntax-error="jsonSyntaxError"
          :file-content="fileContent"
          :validation="validation"
          :validating="validating"
          :draft="draft"
          :error-count="errorCount"
          :warning-count="warningCount"
          :has-errors="hasErrors"
          :files="files"
          @update:file-content="fileContent = $event"
          @open-guide="helpModal = true"
          @format-json="formatJson"
          @delete-file="confirmDeleteFile"
          @save-file="saveFile(false)"
          @validate="validateDraft(false)"
          @open-file="openFile"
        />

        <EditorChatPanel
          :sessions="sessions"
          :active-session-id="activeSessionId"
          :session="session"
          :chat-input="chatInput"
          :sending="sending"
          :pending-mentions="pendingMentions"
          :mention-menu-open="mentionMenuOpen"
          :mention-query="mentionQuery"
          :filtered-mentions="filteredMentions"
          :expanded-tools="expandedTools"
          :is-running="isRunning"
          :awaiting-stage-confirm="awaitingStageConfirm"
          :has-draft="!!draft"
          :mention-label-for="mentionLabelFor"
          @update:chat-input="chatInput = $event"
          @create-session="createSession(false)"
          @select-session="selectSession"
          @delete-session="deleteSession"
          @quick-prompt="useQuickPrompt"
          @toggle-tool="toggleTool"
          @open-diff="openRevisionDiff"
          @answer-ask="answerAsk"
          @retry-chat="retryChat"
          @confirm-next-stage="confirmNextStage"
          @toggle-mentions="toggleMentionMenu"
          @close-mentions="closeMentionMenu"
          @select-mention="selectMention"
          @remove-mention="removeMention"
          @send="sendChat"
          @cancel="cancelChat"
        />
      </div>
    </div>

    <EditorTavernModal
      v-model:show="tavernModal"
      :tavern-file="tavernFile"
      v-model:tavernControl="tavernControl"
      v-model:tavernImportBook="tavernImportBook"
      v-model:tavernRole="tavernRole"
      v-model:tavernCharacterId="tavernCharacterId"
      :tavern-importing="tavernImporting"
      :tavern-characters="tavernCharacters"
      @file-change="onTavernFileChange"
      @import="importTavern"
      @export-worldbook="downloadTavernWorldbook"
      @export-card="downloadTavernCard"
    />

    <EditorGuideModal v-model:show="helpModal" :guide-items="guideItems" />

    <EditorScaffoldModal
      v-model:show="scaffoldModal"
      :scaffold-kind="scaffoldKind"
      :scaffold-form="scaffoldForm"
      :scaffold-region-options="scaffoldRegionOptions"
      :scaffold-submitting="scaffoldSubmitting"
      @submit="submitScaffold"
    />

    <EditorDiffModal
      v-model:show="diffModal"
      :diff-title="diffTitle"
      :diff-loading="diffLoading"
      :diff-error="diffError"
      :diff-data="diffData"
    />

    <EditorCreateDraftModal
      v-model:show="createModal"
      :create-form="createForm"
      :creating="creating"
      :library-scenarios="libraryScenarios"
      @submit="submitCreate"
    />

    <EditorPublishModal
      v-model:show="publishModal"
      :publish-form="publishForm"
      :publishing="publishing"
      @submit="submitPublish"
    />

    <EditorReferencePreviewModal
      :show="refPreview.open"
      :name="refPreview.name"
      :content="refPreview.content"
      @update:show="refPreview.open = $event"
      @delete="deleteReference(refPreview.name)"
    />
  </div>
</template>

<style scoped>
.editor-screen {
  height: 100vh;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.editor-empty {
  flex: 1; display: flex; flex-direction: column; align-items: center; justify-content: center;
  gap: 10px; color: var(--dim); text-align: center; padding: 40px;
}
.editor-empty h3 { margin: 0; color: var(--text); font-size: 18px; }
.editor-empty p { margin: 0 0 8px; max-width: 440px; font-size: 13px; line-height: 1.7; }
.empty-icon {
  width: 72px; height: 72px; border-radius: 20px; display: flex; align-items: center; justify-content: center;
  background: var(--accent-soft); color: var(--accent-2);
}
.editor-body { flex: 1; min-height: 0; display: flex; flex-direction: column; padding: 12px 16px 14px; gap: 10px; }
.published-banner { flex: none; padding: 10px 16px 0; }
.editor-grid {
  flex: 1; min-height: 0;
  display: grid;
  grid-template-columns: 250px minmax(0, 1fr) minmax(360px, 420px);
  gap: 12px;
}
@media (max-width: 1180px) {
  .editor-grid { grid-template-columns: 210px minmax(0, 1fr) minmax(320px, 360px); }
}
@media (max-width: 900px) {
  .editor-screen { height: auto; min-height: 100vh; overflow: visible; }
  .editor-grid { grid-template-columns: 1fr; gap: 10px; }
  .editor-body { padding: 10px; }
}
</style>
