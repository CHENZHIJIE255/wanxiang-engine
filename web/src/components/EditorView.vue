<script setup>
import { ref, onMounted, onBeforeUnmount, watch, defineAsyncComponent } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  NButton, NInput, NSelect, NModal, NTag, NAlert, NSpin, NEmpty, NTooltip
} from 'naive-ui'
import {
  ArrowLeft, Plus, Copy, Save, Trash2, FileText, RefreshCw, CheckCircle2,
  AlertTriangle, XCircle, Play, Upload, Send, Square, RotateCcw, History,
  Bot, User, Wrench, Sparkles, Eye, ChevronDown, ChevronRight,
  MessageSquarePlus, BookOpen, Clock3, Loader2, Braces, CircleDot, Paperclip,
  Folder, FolderOpen, Info, CircleHelp
} from 'lucide-vue-next'
import LanguageSwitch from './LanguageSwitch.vue'
import { api } from '../api'
import { useEditorAgent } from '../composables/useEditorAgent'
import { useEditorWorkspace } from '../composables/useEditorWorkspace'

const CodeEditor = defineAsyncComponent(() => import('./CodeEditor.vue'))
const emit = defineEmits(['portal', 'play'])
const { t, locale } = useI18n()
const draftId = ref(localStorage.getItem('wanxiang.editor.draftId') || '')

const {
  sessions, activeSessionId, session, chatInput, sending,
  mentionOptions, pendingMentions, mentionMenuOpen, mentionMenuForced, mentionQuery,
  expandedTools, chatScrollEl,
  isRunning, isWindow, statusType, mentionCatalog, filteredMentions, awaitingStageConfirm,
  loadSessions, closeStream, loadMentionOptions, mentionLabelFor, toggleMentionMenu, closeMentionMenu,
  selectMention, removeMention, selectSession, createSession, deleteSession,
  sendChat, cancelChat, retryChat, useQuickPrompt, answerAsk, confirmNextStage, toggleTool,
  resetSessionSignature,
} = useEditorAgent({ draftId, refreshAfterAgentChange })

const {
  drafts, libraryScenarios, draft, files, collapsedFolders, references, selectedPath,
  fileContent, originalContent, fileExists, fileLoading, fileSaving, saveState, lastSavedAt, autoSaveTimer,
  loading, validation, validating, publishing, previewing, revisions, published, helpModal,
  diffModal, diffLoading, diffError, diffData, scaffoldModal, scaffoldKind, scaffoldSubmitting, scaffoldForm,
  scaffoldRegionOptions, createModal, creating, createForm, publishModal, publishForm, refDrag, refInput,
  refUploading, refPreview, tavernModal, tavernFile, tavernControl, tavernImportBook, tavernRole, tavernImporting,
  tavernCharacterId, tavernCharacters, dirty, jsonSyntaxError, diffTitle, saveStatusText, currentRevision, errorCount,
  warningCount, hasErrors, countTreeFiles, sortTreeChildren, fileTree, fileTreeRows, toggleFolder, expandAncestors,
  createModeOptions, languageOptions, sourceOptions, scaffoldControlOptions, scaffoldArcKindOptions, scaffoldPromptStageOptions, tavernControlOptions, tavernCharacterOptions,
  fileHelp, selectedFileHelp, guideItems, agentStatusLabel, draftValidationLabel, cancelAutoSave, fmtTime, fmtBytes,
  prettyJson, toolArgsPreview, loadDrafts, selectDraft, refreshDraftMeta, confirmDiscard, openCreateModal, submitCreate,
  confirmDeleteDraft, publishDraftFromList, loadFiles, refreshFiles, loadScaffoldRegionOptions, confirmSplitWorld, openScaffold, submitScaffold,
  openFile, saveFile, scheduleAutoSave, formatJson, confirmDeleteFile, validateDraft, openPublishModal, submitPublish,
  startPreview, loadRevisions, openRevisionDiff, restoreRevision, triggerRefUpload, uploadReferenceFiles, onRefInput, onRefDrop,
  openReference, deleteReference, loadTavernCharacters, openTavernModal, onTavernFileChange, importTavern, downloadTavernWorldbook, downloadTavernCard,
} = useEditorWorkspace({
  emit,
  draftId,
  agent: {
    sessions, session, activeSessionId, closeStream, resetSessionSignature,
    loadSessions, loadMentionOptions, pendingMentions, mentionMenuOpen, mentionMenuForced,
  },
})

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

watch(fileContent, () => {
  if (fileLoading.value || !selectedPath.value || !dirty.value) return
  saveState.value = 'dirty'
  scheduleAutoSave()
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
    <header class="topbar editor-topbar">
      <NButton quaternary size="small" @click="emit('portal')">
        <template #icon><ArrowLeft :size="16" /></template>
        {{ t('editor.backPortal') }}
      </NButton>
      <div class="brand-mark small"><Sparkles :size="16" /></div>
      <div class="editor-title-wrap">
        <div class="editor-title">{{ t('editor.title') }}</div>
        <div class="editor-subtitle">{{ draft ? `${draft.name} · rev ${currentRevision} · ${draft.language}` : t('editor.noDraft') }}</div>
      </div>
      <div class="editor-draft-select">
        <NSelect
          v-if="drafts.length"
          size="small"
          :value="draftId"
          :options="drafts.map(d => ({ label: d.name || d.draftId, value: d.draftId }))"
          :placeholder="t('editor.selectDraft')"
          @update:value="selectDraft"
        />
      </div>
      <span class="spacer"></span>
      <LanguageSwitch />
      <NButton size="small" secondary @click="loadDrafts">
        <template #icon><RefreshCw :size="14" /></template>
        {{ t('editor.refresh') }}
      </NButton>
      <NButton size="small" secondary @click="openCreateModal">
        <template #icon><Plus :size="14" /></template>
        {{ t('editor.newDraft') }}
      </NButton>
      <template v-if="draft">
        <NButton size="small" :disabled="validating" :loading="validating" @click="validateDraft(false)">
          <template #icon><CheckCircle2 :size="14" /></template>
          {{ t('editor.validate') }}
        </NButton>
        <NButton size="small" type="primary" :loading="previewing" @click="startPreview">
          <template #icon><Play :size="14" /></template>
          {{ t('editor.preview') }}
        </NButton>
        <NButton size="small" type="primary" :loading="publishing" @click="openPublishModal">
          <template #icon><Upload :size="14" /></template>
          {{ t('editor.publish') }}
        </NButton>
        <NButton size="small" type="error" secondary @click="confirmDeleteDraft(draftId)">
          <template #icon><Trash2 :size="14" /></template>
          {{ t('editor.deleteDraft') }}
        </NButton>
      </template>
    </header>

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
        <!-- 左侧：草稿列表 + 文件树 + 参考资料 + 修订 -->
        <aside class="editor-side">
          <div class="side-section drafts-section">
            <div class="side-head">
              <span><BookOpen :size="13" /> {{ t('editor.drafts') }}</span>
              <span class="side-head-actions">
                <span class="count-chip">{{ drafts.length }}</span>
                <button class="icon-btn" :title="t('editor.newDraft')" @click="openCreateModal"><Plus :size="12" /></button>
              </span>
            </div>
            <div class="draft-list">
              <div v-for="d in drafts" :key="d.draftId" class="draft-row" :class="{ active: d.draftId === draftId }">
                <button class="draft-main" :title="d.name || d.draftId" @click="selectDraft(d.draftId)">
                  <span class="draft-name">{{ d.name || d.draftId }}</span>
                  <span class="draft-meta">rev {{ d.revision }} · {{ draftValidationLabel(d) }}</span>
                </button>
                <button class="icon-btn" :title="t('editor.publish')" @click="publishDraftFromList(d)"><Upload :size="12" /></button>
                <button class="icon-btn danger" :title="t('editor.deleteDraftTitle')" @click="confirmDeleteDraft(d.draftId)"><Trash2 :size="12" /></button>
              </div>
              <div v-if="!drafts.length" class="side-empty">{{ t('editor.noDrafts') }}</div>
            </div>
          </div>
          <div class="side-section">
            <div class="side-head">
              <span><FileText :size="13" /> {{ t('editor.files') }}</span>
              <span class="side-head-actions">
                <span class="count-chip">{{ files.length }}</span>
                <button class="icon-btn" :title="t('editor.refreshFiles')" @click="refreshFiles"><RefreshCw :size="12" /></button>
              </span>
            </div>
            <div class="scaffold-bar">
              <button @click="openScaffold('region')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.region') }}</button>
              <button @click="openScaffold('faction')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.faction') }}</button>
              <button @click="openScaffold('item')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.item') }}</button>
              <button @click="openScaffold('template')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.template') }}</button>
              <button @click="openScaffold('prompt')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.prompt') }}</button>
              <button @click="openScaffold('character')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.character') }}</button>
              <button @click="openScaffold('arc')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.arc') }}</button>
            </div>
            <div class="scaffold-bar">
              <button type="button" :title="t('editor.splitWorld.confirm')" @click="confirmSplitWorld"><FolderOpen :size="10" /> {{ t('editor.splitWorld.button') }}</button>
              <button type="button" :title="t('editor.tavern.title')" @click="openTavernModal"><BookOpen :size="10" /> {{ t('editor.tavern.button') }}</button>
            </div>
            <div class="file-tree">
              <template v-for="row in fileTreeRows" :key="`${row.type}:${row.path}`">
                <button
                  v-if="row.type === 'folder'"
                  class="file-row folder-row"
                  :style="{ paddingLeft: `${6 + row.depth * 12}px` }"
                  :title="row.path"
                  @click="toggleFolder(row.path)"
                >
                  <component :is="row.isOpen ? ChevronDown : ChevronRight" :size="11" class="tree-chevron" />
                  <component :is="row.isOpen ? FolderOpen : Folder" :size="12" />
                  <span class="file-path">{{ row.name }}</span>
                  <span class="file-size">{{ row.count }}</span>
                </button>
                <button
                  v-else
                  class="file-row file-leaf"
                  :class="{ active: selectedPath === row.path }"
                  :style="{ paddingLeft: `${21 + row.depth * 12}px` }"
                  :title="`${row.path}\n${fileHelp(row.path)}`"
                  @click="openFile(row.path)"
                >
                  <FileText :size="12" />
                  <span class="file-path">{{ row.name }}</span>
                  <span class="file-size">{{ fmtBytes(row.size) }}</span>
                </button>
              </template>
              <div v-if="!files.length" class="side-empty">{{ t('common.empty') }}</div>
            </div>
          </div>

          <div class="side-section">
            <div class="side-head">
              <span><BookOpen :size="13" /> {{ t('editor.refs.title') }}</span>
              <span class="count-chip">{{ references.length }}</span>
            </div>
            <div
              class="ref-drop"
              :class="{ dragging: refDrag }"
              @dragover.prevent="refDrag = true"
              @dragleave.prevent="refDrag = false"
              @drop.prevent="onRefDrop"
              @click="triggerRefUpload"
            >
              <Upload :size="14" />
              <span>{{ refUploading ? t('editor.refs.uploading') : t('editor.refs.dropHint') }}</span>
              <input ref="refInput" type="file" multiple class="hidden-input" accept=".txt,.md,.markdown,.json,.jsonl,.csv,.yaml,.yml,.html,.htm" @change="onRefInput" />
            </div>
            <div class="ref-list">
              <div v-for="r in references" :key="r.id" class="ref-row">
                <button class="ref-name" :title="r.name" @click="openReference(r.name)"><Paperclip :size="11" /> {{ r.name }}</button>
                <span class="file-size">{{ fmtBytes(r.size) }}</span>
                <button class="icon-btn danger" :title="t('editor.refs.deleteTitle')" @click="deleteReference(r.name)"><Trash2 :size="12" /></button>
              </div>
              <div v-if="!references.length" class="side-empty">{{ t('editor.refs.empty') }}</div>
            </div>
          </div>

          <div class="side-section">
            <div class="side-head">
              <span><History :size="13" /> {{ t('editor.revisions') }}</span>
              <span class="count-chip">{{ revisions.revisions?.length || 0 }}</span>
            </div>
            <div class="revision-list">
              <div v-for="r in [...(revisions.revisions || [])].reverse().slice(0, 12)" :key="r.revision" class="revision-row">
                <div class="rev-main">
                  <b>r{{ r.revision }}</b>
                  <span class="rev-summary" :title="r.summary">{{ r.summary }}</span>
                </div>
                <button
                  class="icon-btn"
                  :title="t('editor.viewDiff')"
                  @click="openRevisionDiff(r.revision)"
                ><Eye :size="12" /></button>
                <button
                  v-if="r.revision !== currentRevision"
                  class="icon-btn"
                  :title="t('editor.restore')"
                  @click="restoreRevision(r.revision)"
                ><RotateCcw :size="12" /></button>
              </div>
            </div>
          </div>
        </aside>

        <!-- 中间：编辑器 + 校验结果 -->
        <main class="editor-main">
          <div class="file-toolbar">
            <div class="file-title">
              <FileText :size="14" />
              <span>{{ selectedPath || t('editor.noFile') }}</span>
              <span v-if="saveStatusText" class="save-status" :class="{ dirty, error: saveState === 'error' }">{{ saveStatusText }}</span>
            </div>
            <span class="spacer"></span>
            <NButton size="tiny" secondary @click="helpModal = true">
              <template #icon><CircleHelp :size="12" /></template>
              {{ t('editor.guideButton') }}
            </NButton>
            <NButton v-if="selectedPath?.endsWith('.json')" size="tiny" secondary @click="formatJson">
              <template #icon><Braces :size="12" /></template>
              {{ t('editor.formatJson') }}
            </NButton>
            <NButton v-if="selectedPath && selectedPath !== 'scenario.json'" size="tiny" secondary type="error" @click="confirmDeleteFile(selectedPath)">
              <template #icon><Trash2 :size="12" /></template>
              {{ t('editor.deleteFile') }}
            </NButton>
            <NButton size="tiny" type="primary" :disabled="!selectedPath || !dirty || fileSaving" :loading="fileSaving" @click="saveFile(false)">
              <template #icon><Save :size="12" /></template>
              {{ t('editor.save') }}
            </NButton>
          </div>
          <NAlert v-if="jsonSyntaxError" type="error" :bordered="false" class="mini-alert json-syntax-alert">
            <template v-if="jsonSyntaxError.line">{{ t('editor.jsonSyntaxErrorPos', { line: jsonSyntaxError.line, col: jsonSyntaxError.col, msg: jsonSyntaxError.message }) }}</template>
            <template v-else>{{ t('editor.jsonSyntaxError', { msg: jsonSyntaxError.message }) }}</template>
          </NAlert>
          <div v-if="selectedPath" class="file-help">
            <Info :size="13" />
            <span><b>{{ selectedPath }}</b> · {{ selectedFileHelp }}</span>
          </div>
          <div class="code-wrap">
            <NSpin v-if="fileLoading" size="large" />
            <CodeEditor
              v-else-if="selectedPath"
              v-model="fileContent"
              :filename="selectedPath"
            />
            <div v-else class="editor-placeholder">{{ t('editor.pickFile') }}</div>
          </div>

          <div class="validation-panel">
            <div class="validation-head">
              <span><CheckCircle2 :size="13" /> {{ t('editor.validationTitle') }}</span>
              <span class="spacer"></span>
              <NTag v-if="validation || draft?.lastValidation?.checkedAt || errorCount || warningCount" size="small" :type="hasErrors ? 'error' : 'success'" round :bordered="false">
                {{ t('editor.errCount', { n: errorCount }) }} · {{ t('editor.warnCount', { n: warningCount }) }}
              </NTag>
              <NButton size="tiny" secondary :loading="validating" @click="validateDraft(false)">{{ t('editor.validate') }}</NButton>
            </div>
            <div v-if="validation" class="validation-lists">
              <div v-if="validation.errors?.length" class="issue-group errors">
                <div v-for="(issue, idx) in validation.errors.slice(0, 50)" :key="'e' + idx" class="issue-row">
                  <XCircle :size="12" />
                  <span class="issue-path" :title="issue.field">{{ issue.path }}<template v-if="issue.field"> · {{ issue.field }}</template></span>
                  <span class="issue-msg">{{ issue.message }}</span>
                  <button v-if="issue.path && files.some(f => f.path === issue.path)" class="link-btn" @click="openFile(issue.path)">{{ t('editor.open') }}</button>
                </div>
              </div>
              <div v-if="validation.warnings?.length" class="issue-group warnings">
                <div v-for="(issue, idx) in validation.warnings.slice(0, 40)" :key="'w' + idx" class="issue-row">
                  <AlertTriangle :size="12" />
                  <span class="issue-path" :title="issue.field">{{ issue.path }}<template v-if="issue.field"> · {{ issue.field }}</template></span>
                  <span class="issue-msg">{{ issue.message }}</span>
                  <button v-if="issue.path && files.some(f => f.path === issue.path)" class="link-btn" @click="openFile(issue.path)">{{ t('editor.open') }}</button>
                </div>
              </div>
              <div v-if="validation.valid && !validation.warnings?.length" class="all-good"><CheckCircle2 :size="14" /> {{ t('editor.validationClean') }}</div>
            </div>
            <div v-else class="side-empty validation-idle">{{ t('editor.validationHint') }}</div>
          </div>
        </main>

        <!-- 右侧：AI Agent 对话 -->
        <aside class="editor-chat">
          <div class="chat-head">
            <div class="chat-head-title"><Bot :size="15" /> {{ t('editor.chat.title') }}</div>
            <span class="spacer"></span>
            <NButton size="tiny" secondary @click="createSession(false)">
              <template #icon><MessageSquarePlus :size="12" /></template>
              {{ t('editor.chat.new') }}
            </NButton>
          </div>
          <div class="chat-session-bar">
            <NSelect
              v-if="sessions.length"
              size="tiny"
              :value="activeSessionId"
              :options="sessions.map(s => ({ label: `${s.title || s.id} · ${agentStatusLabel(s.status)}`, value: s.id }))"
              @update:value="selectSession"
            />
            <span v-if="session" class="chat-status" :class="session.status">{{ agentStatusLabel(session.status) }}</span>
            <button v-if="activeSessionId" class="icon-btn danger" :title="t('editor.chat.deleteTitle')" @click="deleteSession(activeSessionId)"><Trash2 :size="12" /></button>
          </div>

          <div v-if="session?.plan?.length" class="plan-panel">
            <div class="plan-title"><CircleDot :size="12" /> {{ t('editor.chat.plan') }}</div>
            <div v-for="p in session.plan" :key="p.id" class="plan-row" :class="p.status">
              <span class="plan-dot"></span>
              <span class="plan-text">{{ p.title }}</span>
              <span class="plan-state">{{ t(`editor.chat.planStatus.${p.status}`) }}</span>
            </div>
          </div>

          <div ref="chatScrollEl" class="chat-messages">
            <div v-if="!session || !(session.messages || []).length" class="chat-welcome">
              <div class="chat-welcome-icon"><Sparkles :size="22" /></div>
              <h4>{{ t('editor.chat.welcomeTitle') }}</h4>
              <p>{{ t('editor.chat.welcomeDesc') }}</p>
              <div class="quick-prompts">
                <button @click="useQuickPrompt('full')">{{ t('editor.chat.quickLabel.full') }}</button>
                <button @click="useQuickPrompt('world')">{{ t('editor.chat.quickLabel.world') }}</button>
                <button @click="useQuickPrompt('fix')">{{ t('editor.chat.quickLabel.fix') }}</button>
              </div>
            </div>
            <template v-else>
              <template v-for="m in session.messages" :key="m.id">
                <div v-if="m.role === 'user'" class="msg msg-user">
                  <div class="msg-avatar"><User :size="13" /></div>
                  <div class="msg-body">
                    <div class="msg-meta"><b>{{ t('editor.chat.you') }}</b><span>{{ fmtTime(m.time) }}</span></div>
                    <div v-if="m.mentions?.length" class="msg-mentions">
                      <span v-for="(mm, mi) in m.mentions" :key="mi" class="mention-chip small">@{{ mentionLabelFor(mm) }}</span>
                    </div>
                    <div class="msg-content">{{ m.content }}</div>
                  </div>
                </div>

                <div v-else-if="m.role === 'assistant' && m.kind === 'tool_call'" class="msg msg-tool-call">
                  <div class="msg-avatar tool"><Wrench :size="13" /></div>
                  <div class="msg-body">
                    <div class="msg-meta"><b>{{ t('editor.chat.toolCall') }} · {{ m.tool }}</b><span>{{ fmtTime(m.time) }}</span></div>
                    <div v-if="m.content" class="msg-content thought">{{ m.content }}</div>
                    <code class="tool-args" @click="toggleTool(m.id)">{{ toolArgsPreview(m.args) }}</code>
                  </div>
                </div>

                <div v-else-if="m.role === 'tool'" class="msg msg-tool-result" :class="{ failed: m.ok === false }">
                  <div class="tool-result-head" @click="toggleTool(m.id)">
                    <component :is="expandedTools[m.id] ? ChevronDown : ChevronRight" :size="12" />
                    <Wrench :size="12" />
                    <b>{{ m.tool }}</b>
                    <NTag size="tiny" :type="m.ok === false ? 'error' : 'success'" round :bordered="false">{{ m.ok === false ? t('editor.chat.toolFailed') : t('editor.chat.toolOk') }}</NTag>
                    <span class="spacer"></span>
                    <span class="msg-time">{{ fmtTime(m.time) }}</span>
                  </div>
                  <pre v-if="expandedTools[m.id]" class="tool-result-body">{{ m.content }}</pre>
                  <div v-else-if="m.ok === false" class="tool-error-preview">{{ m.content }}</div>
                </div>

                <div v-else-if="m.role === 'assistant' && m.kind === 'ask'" class="msg msg-assistant ask">
                  <div class="msg-avatar bot"><Bot :size="13" /></div>
                  <div class="msg-body">
                    <div class="msg-meta"><b>{{ t('editor.chat.askUser') }}</b><span>{{ fmtTime(m.time) }}</span></div>
                    <div class="msg-content">{{ m.content }}</div>
                    <div v-if="m.diffFrom != null && m.diffTo > m.diffFrom" class="msg-diff-actions">
                      <button type="button" class="link-btn" @click="openRevisionDiff(m.diffTo, m.diffFrom)">
                        <Eye :size="12" /> {{ t('editor.chat.viewTurnDiff', { from: m.diffFrom, to: m.diffTo }) }}
                      </button>
                    </div>
                    <div v-if="m.ask?.options?.length" class="ask-options">
                      <button v-for="(opt, i) in m.ask.options" :key="i" :disabled="isRunning" @click="answerAsk(opt)">{{ opt }}</button>
                    </div>
                  </div>
                </div>

                <div v-else-if="m.role === 'assistant' && (m.kind === 'error' || m.kind === 'invalid')" class="msg msg-system error">
                  <AlertTriangle :size="13" />
                  <div class="msg-content">{{ m.kind === 'invalid' ? (m.error ? t('editor.chat.invalidOutputWithReason', { reason: m.error }) : t('editor.chat.invalidOutput')) : m.content }}</div>
                </div>

                <div v-else-if="m.role === 'assistant'" class="msg msg-assistant">
                  <div class="msg-avatar bot"><Bot :size="13" /></div>
                  <div class="msg-body">
                    <div class="msg-meta"><b>{{ t('editor.chat.agent') }}</b><span>{{ fmtTime(m.time) }}</span></div>
                    <div class="msg-content">{{ m.content }}</div>
                    <div v-if="m.diffFrom != null && m.diffTo > m.diffFrom" class="msg-diff-actions">
                      <button type="button" class="link-btn" @click="openRevisionDiff(m.diffTo, m.diffFrom)">
                        <Eye :size="12" /> {{ t('editor.chat.viewTurnDiff', { from: m.diffFrom, to: m.diffTo }) }}
                      </button>
                    </div>
                  </div>
                </div>
              </template>
              <div v-if="isRunning" class="chat-thinking"><Loader2 :size="13" class="spin" /> {{ t('editor.chat.running') }}</div>
            </template>
          </div>

          <div v-if="session?.lastError && session.status === 'error'" class="chat-error-bar">
            <span :title="session.lastError">{{ session.lastError }}</span>
            <NButton size="tiny" secondary :disabled="isRunning" @click="retryChat">{{ t('editor.chat.retry') }}</NButton>
          </div>

          <div v-if="session?.usage" class="chat-usage">
            <Clock3 :size="11" />
            {{ t('editor.chat.usage', {
              req: session.usage.requests || 0,
              tokens: session.usage.totalTokens || 0,
              sec: ((session.usage.elapsedMs || 0) / 1000).toFixed(1)
            }) }}
          </div>

          <div v-if="awaitingStageConfirm" class="stage-confirm-bar">
            <span>{{ t('editor.chat.stageConfirmHint') }}</span>
            <NButton size="tiny" type="primary" :disabled="isRunning" @click="confirmNextStage">
              {{ t('editor.chat.stageConfirm') }}
            </NButton>
          </div>

          <div class="chat-input-wrap">
            <div v-if="mentionMenuOpen" class="mention-menu">
              <div class="mention-menu-head">
                <span>{{ t('editor.chat.mentions.menuTitle') }}</span>
                <span class="mention-menu-tip">{{ mentionQuery ? t('editor.chat.mentions.filterHint', { q: mentionQuery }) : t('editor.chat.mentions.hint') }}</span>
                <button type="button" class="mention-close" :title="t('common.close')" @click="closeMentionMenu">×</button>
              </div>
              <div v-if="!filteredMentions.length" class="mention-empty">{{ t('editor.chat.mentions.empty') }}</div>
              <button
                v-for="opt in filteredMentions.slice(0, 50)"
                :key="`${opt.type}:${opt.id}`"
                type="button"
                class="mention-option"
                @mousedown.prevent="selectMention(opt)"
              >
                <span class="mention-token">{{ opt.token }}</span>
                <span class="mention-hint">{{ opt.displayHint }}</span>
              </button>
            </div>
            <div v-if="pendingMentions.length" class="pending-mentions">
              <span v-for="(pm, pi) in pendingMentions" :key="`${pm.type}:${pm.id}:${pi}`" class="mention-chip">
                @{{ pm.label }}
                <button type="button" :title="t('editor.chat.mentions.remove')" @click="removeMention(pi)">×</button>
              </span>
            </div>
            <NInput
              id="editor-chat-input"
              v-model:value="chatInput"
              type="textarea"
              :autosize="{ minRows: 2, maxRows: 6 }"
              :placeholder="t('editor.chat.placeholder')"
              :disabled="sending || isRunning"
              @keydown.enter.exact.prevent="sendChat"
              @keydown.esc="closeMentionMenu"
            />
            <div class="chat-actions">
              <NButton size="tiny" secondary :disabled="isRunning || !draft" @click="toggleMentionMenu">
                @ {{ t('editor.chat.mentions.button') }}
              </NButton>
              <span class="spacer"></span>
              <NButton v-if="isRunning" size="small" type="error" secondary @click="cancelChat">
                <template #icon><Square :size="12" /></template>
                {{ t('editor.chat.cancel') }}
              </NButton>
              <NButton v-else size="small" type="primary" :loading="sending" :disabled="!chatInput.trim() && !pendingMentions.length" @click="sendChat">
                <template #icon><Send :size="12" /></template>
                {{ t('editor.chat.send') }}
              </NButton>
            </div>
          </div>
        </aside>
      </div>
    </div>

    <!-- SillyTavern 角色卡 / 世界书导入导出 -->
    <NModal v-model:show="tavernModal" preset="card" :title="t('editor.tavern.title')" style="width: min(600px, 94vw)">
      <div class="modal-form">
        <div class="tavern-section">
          <h4>{{ t('editor.tavern.importTitle') }}</h4>
          <div class="form-hint">{{ t('editor.tavern.importHint') }}</div>
          <label>{{ t('editor.tavern.chooseFile') }}</label>
          <input type="file" accept=".png,.json,application/json,image/png" @change="onTavernFileChange" />
          <div v-if="tavernFile" class="form-hint">{{ tavernFile.name }} · {{ Math.max(1, Math.ceil(tavernFile.size / 1024)) }} KB</div>
          <label>{{ t('editor.tavern.control') }}</label>
          <NSelect v-model:value="tavernControl" :options="tavernControlOptions" />
          <label class="check-row">
            <input type="checkbox" v-model="tavernImportBook" />
            <span>{{ t('editor.tavern.importBook') }}</span>
          </label>
          <label>{{ t('editor.tavern.role') }}</label>
          <NInput v-model:value="tavernRole" :placeholder="t('editor.tavern.rolePlaceholder')" maxlength="120" />
          <div>
            <NButton type="primary" :loading="tavernImporting" @click="importTavern">
              <template #icon><Upload :size="12" /></template>
              {{ tavernImporting ? t('editor.tavern.importing') : t('editor.tavern.importButton') }}
            </NButton>
          </div>
        </div>
        <div class="tavern-section">
          <h4>{{ t('editor.tavern.exportTitle') }}</h4>
          <div class="form-hint">{{ t('editor.tavern.exportHint') }}</div>
          <div class="tavern-export-row">
            <NButton secondary size="small" @click="downloadTavernWorldbook">{{ t('editor.tavern.exportWorldbook') }}</NButton>
            <NSelect
              v-model:value="tavernCharacterId"
              :options="tavernCharacterOptions"
              :placeholder="t('editor.tavern.selectCharacter')"
              size="small"
              style="min-width: 160px"
            />
            <NButton secondary size="small" :disabled="!tavernCharacterId" @click="downloadTavernCard">{{ t('editor.tavern.exportCard') }}</NButton>
          </div>
          <div v-if="!tavernCharacterOptions.length" class="form-hint">{{ t('editor.tavern.noCharacters') }}</div>
        </div>
      </div>
      <template #footer>
        <div class="modal-actions">
          <NButton @click="tavernModal = false">{{ t('editor.tavern.close') }}</NButton>
        </div>
      </template>
    </NModal>

    <!-- 剧本文件说明 -->
    <NModal v-model:show="helpModal" preset="card" :title="t('editor.guide.title')" style="width: min(780px, 94vw)">
      <div class="guide-intro">{{ t('editor.guide.intro') }}</div>
      <div class="guide-list">
        <div v-for="item in guideItems" :key="item.file" class="guide-item">
          <div class="guide-file">
            <code>{{ item.file }}</code>
            <NTag size="tiny" :type="item.required ? 'warning' : 'default'" round :bordered="false">
              {{ item.required ? t('editor.guide.required') : t('editor.guide.optional') }}
            </NTag>
          </div>
          <div class="guide-desc">{{ item.desc }}</div>
        </div>
      </div>
      <template #footer>
        <div class="modal-actions">
          <NButton type="primary" @click="helpModal = false">{{ t('common.close') }}</NButton>
        </div>
      </template>
    </NModal>

    <!-- 新建地区 / 派系 / 物品 / 角色 / 支线 -->
    <NModal v-model:show="scaffoldModal" preset="card" :title="t(`editor.scaffold.titles.${scaffoldKind}`)" style="width: min(520px, 92vw)">
      <div class="modal-form">
        <label>{{ scaffoldKind === 'item' ? t('editor.scaffold.itemKey') : t('editor.scaffold.id') }}</label>
        <NInput v-model:value="scaffoldForm.id" :placeholder="t('editor.scaffold.idPlaceholder')" :maxlength="scaffoldKind === 'item' ? 14 : 16" />
        <label>{{ t('editor.scaffold.name') }}</label>
        <NInput v-model:value="scaffoldForm.name" :placeholder="t('editor.scaffold.namePlaceholder')" maxlength="64" />
        <template v-if="scaffoldKind === 'character'">
          <label>{{ t('editor.scaffold.role') }}</label>
          <NInput v-model:value="scaffoldForm.role" :placeholder="t('editor.scaffold.rolePlaceholder')" maxlength="120" />
          <label>{{ t('editor.scaffold.control') }}</label>
          <NSelect v-model:value="scaffoldForm.control" :options="scaffoldControlOptions" />
          <label>{{ t('editor.scaffold.region') }}</label>
          <NSelect
            v-model:value="scaffoldForm.regionId"
            :options="scaffoldRegionOptions"
            clearable
            filterable
            :placeholder="t('editor.scaffold.regionPlaceholder')"
          />
          <div class="form-hint">{{ t('editor.scaffold.regionHint') }}</div>
          <label class="check-row">
            <input type="checkbox" v-model="scaffoldForm.known" />
            <span>{{ t('editor.scaffold.known') }}</span>
          </label>
          <label>{{ t('editor.scaffold.secrets') }}</label>
          <NInput
            v-model:value="scaffoldForm.secrets"
            type="textarea"
            :autosize="{ minRows: 3, maxRows: 8 }"
            :placeholder="t('editor.scaffold.secretsPlaceholder')"
          />
        </template>
        <template v-if="scaffoldKind === 'region'">
          <label>{{ t('editor.scaffold.parentRegion') }}</label>
          <NSelect
            v-model:value="scaffoldForm.parentId"
            :options="scaffoldRegionOptions"
            clearable
            filterable
            :placeholder="t('editor.scaffold.parentRegionPlaceholder')"
          />
          <div class="form-hint">{{ t('editor.scaffold.parentRegionHint') }}</div>
          <label>{{ t('editor.scaffold.currency') }}</label>
          <NInput v-model:value="scaffoldForm.currency" :placeholder="t('editor.scaffold.currencyPlaceholder')" maxlength="30" />
          <div class="form-hint">{{ t('editor.scaffold.currencyHint') }}</div>
        </template>
        <template v-if="scaffoldKind === 'region' || scaffoldKind === 'faction' || scaffoldKind === 'template'">
          <label>{{ t('editor.scaffold.commonKnowledge') }}</label>
          <NInput
            v-model:value="scaffoldForm.commonKnowledge"
            type="textarea"
            :autosize="{ minRows: 3, maxRows: 8 }"
            :placeholder="t('editor.scaffold.commonKnowledgePlaceholder')"
          />
        </template>
        <template v-if="scaffoldKind === 'prompt'">
          <label>{{ t('editor.scaffold.promptStage') }}</label>
          <NSelect v-model:value="scaffoldForm.promptStage" :options="scaffoldPromptStageOptions" />
          <div class="form-hint">{{ t('editor.scaffold.promptStageHint') }}</div>
        </template>
        <template v-if="scaffoldKind === 'arc'">
          <label>{{ t('editor.scaffold.arcKind') }}</label>
          <NSelect v-model:value="scaffoldForm.arcKind" :options="scaffoldArcKindOptions" />
          <label class="check-row">
            <input type="checkbox" v-model="scaffoldForm.setStartArc" />
            <span>{{ t('editor.scaffold.setStartArc') }}</span>
          </label>
        </template>
        <label>{{ t(`editor.scaffold.descriptionLabels.${scaffoldKind}`) }}</label>
        <NInput
          v-model:value="scaffoldForm.description"
          type="textarea"
          :autosize="{ minRows: 3, maxRows: 8 }"
          :placeholder="t('editor.scaffold.descriptionPlaceholder')"
        />
        <div class="form-hint">{{ t('editor.scaffold.hint') }}</div>
      </div>
      <template #footer>
        <div class="modal-actions">
          <NButton @click="scaffoldModal = false">{{ t('common.cancel') }}</NButton>
          <NButton type="primary" :loading="scaffoldSubmitting" @click="submitScaffold">{{ t('common.confirm') }}</NButton>
        </div>
      </template>
    </NModal>

    <!-- 修订差异对比 -->
    <NModal v-model:show="diffModal" preset="card" :title="diffTitle" style="width: min(920px, 96vw)">
      <div class="diff-meta" v-if="diffData">
        <span>{{ diffData.summary }}</span>
        <span v-if="diffData.author" class="muted"> · {{ diffData.author }}</span>
      </div>
      <div v-if="diffLoading" class="diff-loading"><NSpin size="small" /></div>
      <div v-else-if="diffError" class="modal-error">{{ diffError }}</div>
      <div v-else-if="diffData?.changes?.length" class="diff-body">
        <div v-for="ch in diffData.changes" :key="ch.path" class="diff-file">
          <div class="diff-file-head">
            <code>{{ ch.path }}</code>
            <NTag size="tiny" :bordered="false" :type="ch.status === 'added' ? 'success' : (ch.status === 'deleted' ? 'error' : 'warning')">
              {{ t(`editor.diff.status.${ch.status}`) }}
            </NTag>
            <span class="diff-stat add">+{{ ch.additions }}</span>
            <span class="diff-stat del">-{{ ch.deletions }}</span>
            <span v-if="ch.truncated" class="diff-truncated">{{ t('editor.diff.truncated') }}</span>
          </div>
          <div class="diff-lines">
            <div v-for="(ln, i) in ch.lines" :key="i" class="diff-line" :class="ln.type">
              <span class="diff-no">{{ ln.oldLine ?? '' }}</span>
              <span class="diff-no">{{ ln.newLine ?? '' }}</span>
              <span class="diff-sign">{{ ln.type === 'add' ? '+' : (ln.type === 'del' ? '-' : ' ') }}</span>
              <span class="diff-text">{{ ln.text }}</span>
            </div>
          </div>
        </div>
      </div>
      <div v-else class="hint">{{ t('editor.diff.noChanges') }}</div>
      <template #footer>
        <div class="modal-actions">
          <NButton @click="diffModal = false">{{ t('common.close') }}</NButton>
        </div>
      </template>
    </NModal>

    <!-- 新建草稿 -->
    <NModal v-model:show="createModal" preset="card" :title="t('editor.create.title')" style="width: min(520px, 92vw)">
      <div class="modal-form">
        <label>{{ t('editor.create.mode') }}</label>
        <NSelect v-model:value="createForm.mode" :options="createModeOptions" />
        <template v-if="createForm.mode === 'copy'">
          <label>{{ t('editor.create.source') }}</label>
          <NSelect v-model:value="createForm.sourceId" :options="sourceOptions" filterable :placeholder="t('editor.create.pickSource')" />
          <div class="form-hint">{{ t('editor.create.copyHint') }}</div>
        </template>
        <label>{{ t('editor.create.name') }}</label>
        <NInput v-model:value="createForm.name" :placeholder="t('editor.create.namePlaceholder')" maxlength="80" />
        <label>{{ t('editor.create.language') }}</label>
        <NSelect v-model:value="createForm.language" :options="languageOptions" />
        <div v-if="createForm.mode === 'blank'" class="form-hint">{{ t('editor.create.blankHint') }}</div>
      </div>
      <template #footer>
        <div class="modal-actions">
          <NButton @click="createModal = false">{{ t('common.cancel') }}</NButton>
          <NButton type="primary" :loading="creating" @click="submitCreate">{{ t('common.confirm') }}</NButton>
        </div>
      </template>
    </NModal>

    <!-- 发布为新剧本 -->
    <NModal v-model:show="publishModal" preset="card" :title="t('editor.publishTitle')" style="width: min(520px, 92vw)">
      <div class="modal-form">
        <NAlert type="info" :bordered="false">{{ t('editor.publishHint') }}</NAlert>
        <label>{{ t('editor.publishName') }}</label>
        <NInput v-model:value="publishForm.name" maxlength="80" />
        <label>{{ t('editor.publishId') }}</label>
        <NInput v-model:value="publishForm.id" :placeholder="t('editor.publishIdPlaceholder')" maxlength="60" />
        <div class="form-hint">{{ t('editor.publishIdHint') }}</div>
        <label class="check-row">
          <input type="checkbox" v-model="publishForm.keepDraft" />
          <span>{{ t('editor.publishKeepDraft') }}</span>
        </label>
        <div class="form-hint">{{ t('editor.publishDeleteHint') }}</div>
      </div>
      <template #footer>
        <div class="modal-actions">
          <NButton @click="publishModal = false">{{ t('common.cancel') }}</NButton>
          <NButton type="primary" :loading="publishing" @click="submitPublish">{{ t('editor.publishConfirm') }}</NButton>
        </div>
      </template>
    </NModal>

    <!-- 参考资料预览 -->
    <NModal v-model:show="refPreview.open" preset="card" :title="`${t('editor.refs.previewTitle')} · ${refPreview.name}`" style="width: min(760px, 94vw)">
      <pre class="ref-preview-body">{{ refPreview.content }}</pre>
      <template #footer>
        <div class="modal-actions">
          <NButton type="error" secondary @click="deleteReference(refPreview.name)">{{ t('editor.refs.deleteTitle') }}</NButton>
          <NButton @click="refPreview.open = false">{{ t('common.close') }}</NButton>
        </div>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
.editor-screen {
  height: 100vh;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.editor-topbar { flex: none; gap: 8px; }
.editor-title-wrap { display: flex; flex-direction: column; line-height: 1.2; min-width: 140px; }
.editor-title { font-size: 13px; font-weight: 700; color: var(--text); }
.editor-subtitle { font-size: 11px; color: var(--dim); max-width: 280px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.editor-draft-select { width: 200px; }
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
.editor-published { flex: none; }
.editor-grid {
  flex: 1; min-height: 0;
  display: grid;
  grid-template-columns: 250px minmax(0, 1fr) minmax(360px, 420px);
  gap: 12px;
}
.editor-side, .editor-main, .editor-chat {
  min-height: 0; display: flex; flex-direction: column;
  border: 1px solid var(--line); border-radius: 14px;
  background: rgba(23, 26, 32, .92);
  overflow: hidden;
}
.editor-side { overflow-y: auto; padding: 10px; gap: 10px; }
.side-section { border: 1px solid var(--line-soft); border-radius: 10px; padding: 8px; background: rgba(17, 20, 25, .5); }
.side-head {
  display: flex; align-items: center; justify-content: space-between;
  font-size: 11.5px; color: var(--text-soft); font-weight: 600; margin-bottom: 6px;
}
.side-head span:first-child { display: inline-flex; align-items: center; gap: 5px; }
.side-head-actions { display: inline-flex; align-items: center; gap: 4px; }
.count-chip { font-size: 10px; color: var(--dim); background: #12151a; border: 1px solid var(--line-soft); border-radius: 999px; padding: 1px 6px; }
.scaffold-bar { display: flex; flex-wrap: wrap; gap: 4px; margin-bottom: 6px; }
.scaffold-bar button {
  display: inline-flex; align-items: center; gap: 2px;
  background: #1b1f26; border: 1px solid var(--line); color: var(--text-soft);
  border-radius: 6px; padding: 3px 6px; font-size: 10.5px; cursor: pointer;
}
.scaffold-bar button:hover { border-color: var(--accent); color: var(--accent-2); }
.check-row { display: flex !important; align-items: center; gap: 6px; cursor: pointer; color: var(--text-soft); font-size: 11.5px; }
.check-row input { accent-color: #d9a441; }
.file-tree, .revision-list, .ref-list { display: flex; flex-direction: column; gap: 2px; max-height: 240px; overflow-y: auto; }
.file-row {
  display: flex; align-items: center; gap: 5px; width: 100%;
  background: transparent; border: 0; color: var(--text-soft);
  padding: 4px 6px; border-radius: 6px; cursor: pointer; text-align: left; font-size: 11.5px;
}
.file-row:hover { background: rgba(255, 255, 255, .04); color: var(--text); }
.file-row.active { background: var(--accent-soft); color: var(--accent-2); }
.folder-row { color: var(--text-soft); font-weight: 600; }
.folder-row:hover { color: var(--accent-2); }
.tree-chevron { flex: none; color: var(--dim); }
.file-leaf { font-size: 11px; }
.file-path { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.file-size { font-size: 10px; color: var(--dim); flex: none; }
.side-empty { font-size: 11px; color: var(--dim); padding: 6px 4px; line-height: 1.5; }
.draft-list { display: flex; flex-direction: column; gap: 3px; max-height: 190px; overflow-y: auto; }
.draft-row {
  display: flex; align-items: center; gap: 2px; padding: 3px 4px;
  border: 1px solid transparent; border-radius: 7px; background: rgba(17, 20, 25, .55);
}
.draft-row.active { border-color: rgba(217, 164, 65, .4); background: var(--accent-soft); }
.draft-main {
  flex: 1; min-width: 0; display: flex; flex-direction: column; align-items: flex-start; gap: 1px;
  background: transparent; border: 0; padding: 2px 3px; cursor: pointer; text-align: left;
}
.draft-name { width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--text); font-size: 11.5px; font-weight: 600; }
.draft-row.active .draft-name { color: var(--accent-2); }
.draft-meta { font-size: 9.5px; color: var(--dim); }
.save-status { font-size: 10px; color: var(--dim); white-space: nowrap; }
.save-status.dirty { color: var(--accent-2); }
.save-status.error { color: var(--danger); }
.ref-drop {
  display: flex; align-items: center; gap: 6px; padding: 8px; border-radius: 8px;
  border: 1px dashed var(--line); color: var(--dim); font-size: 11px; cursor: pointer;
  transition: all .15s ease; margin-bottom: 6px;
}
.ref-drop:hover, .ref-drop.dragging { border-color: var(--accent); color: var(--accent-2); background: var(--accent-soft); }
.ref-row { display: flex; align-items: center; gap: 4px; font-size: 11px; padding: 2px 0; }
.ref-name {
  flex: 1; display: inline-flex; align-items: center; gap: 4px; background: transparent; border: 0;
  color: var(--text-soft); cursor: pointer; text-align: left; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; padding: 2px 0;
}
.ref-name:hover { color: var(--accent-2); }
.revision-row { display: flex; align-items: center; gap: 4px; font-size: 11px; padding: 3px 0; }
.rev-main { flex: 1; display: flex; gap: 5px; overflow: hidden; }
.rev-main b { color: var(--accent-2); flex: none; }
.rev-summary { color: var(--dim); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.icon-btn {
  background: transparent; border: 0; color: var(--dim); cursor: pointer; padding: 2px; border-radius: 5px;
  display: inline-flex; align-items: center; justify-content: center;
}
.icon-btn:hover { color: var(--accent-2); background: rgba(255, 255, 255, .05); }
.icon-btn.danger:hover { color: var(--danger); }

.editor-main { overflow: hidden; }
.file-toolbar {
  flex: none; display: flex; align-items: center; gap: 6px; padding: 8px 10px;
  border-bottom: 1px solid var(--line-soft); background: rgba(17, 20, 25, .6);
}
.file-title { display: flex; align-items: center; gap: 6px; font-size: 12px; color: var(--text-soft); overflow: hidden; }
.file-title span:first-of-type { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.file-help {
  flex: none; display: flex; align-items: flex-start; gap: 7px; padding: 6px 10px;
  border-bottom: 1px solid var(--line-soft); background: rgba(126, 168, 216, .08);
  color: var(--text-soft); font-size: 11.5px; line-height: 1.55;
}
.file-help svg { flex: none; margin-top: 2px; color: #9fc1e6; }
.file-help b { color: var(--text); font-weight: 600; }
.guide-intro { font-size: 12px; color: var(--text-soft); line-height: 1.65; margin-bottom: 10px; }
.guide-list { display: flex; flex-direction: column; gap: 8px; max-height: 62vh; overflow-y: auto; padding-right: 4px; }
.guide-item { border: 1px solid var(--line-soft); border-radius: 9px; padding: 8px 10px; background: rgba(15, 17, 22, .45); }
.guide-file { display: flex; align-items: center; gap: 8px; margin-bottom: 4px; }
.guide-file code { font-family: ui-monospace, Consolas, monospace; font-size: 11.5px; color: var(--accent-2); }
.guide-desc { font-size: 11.5px; color: var(--text-soft); line-height: 1.6; }
.code-wrap { flex: 1; min-height: 160px; display: flex; flex-direction: column; position: relative; }
.code-editor {
  flex: 1; width: 100%; resize: none; border: 0; outline: none;
  background: #0f1216; color: #e6e1d5; padding: 12px 14px;
  font-family: ui-monospace, "SFMono-Regular", Consolas, "Liberation Mono", monospace;
  font-size: 12.5px; line-height: 1.6; tab-size: 2;
}
.code-wrap .n-spin { margin: auto; }
.code-wrap :deep(.code-editor-cm) { flex: 1; min-height: 0; }
.code-wrap :deep(.cm-editor) { height: 100%; }
.editor-placeholder { margin: auto; color: var(--dim); font-size: 12px; padding: 30px; text-align: center; }
.validation-panel {
  flex: none; max-height: 32%; min-height: 86px; display: flex; flex-direction: column;
  border-top: 1px solid var(--line-soft); background: rgba(15, 17, 22, .65);
}
.validation-head {
  flex: none; display: flex; align-items: center; gap: 8px; padding: 6px 10px;
  font-size: 11.5px; color: var(--text-soft); border-bottom: 1px solid var(--line-soft);
}
.validation-head > span:first-child { display: inline-flex; align-items: center; gap: 5px; }
.validation-lists { overflow-y: auto; padding: 4px 8px 8px; }
.issue-group { display: flex; flex-direction: column; gap: 2px; margin-top: 4px; }
.issue-row { display: flex; align-items: flex-start; gap: 6px; font-size: 11px; line-height: 1.45; padding: 2px 0; }
.issue-row svg { flex: none; margin-top: 2px; }
.issue-group.errors .issue-row { color: #f0a39d; }
.issue-group.warnings .issue-row { color: #e7c27c; }
.issue-path { flex: none; max-width: 36%; color: var(--dim); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.issue-msg { flex: 1; color: var(--text-soft); }
.link-btn { background: transparent; border: 0; color: var(--accent-2); font-size: 10.5px; cursor: pointer; padding: 0 2px; text-decoration: underline; }
.all-good { display: flex; align-items: center; gap: 6px; color: var(--ok); font-size: 12px; padding: 8px 4px; }
.validation-idle { padding: 10px 4px; }

.editor-chat { overflow: hidden; }
.chat-head {
  flex: none; display: flex; align-items: center; gap: 6px; padding: 8px 10px;
  border-bottom: 1px solid var(--line-soft); background: rgba(17, 20, 25, .6);
}
.chat-head-title { display: inline-flex; align-items: center; gap: 6px; font-size: 12.5px; font-weight: 700; color: var(--text); }
.chat-session-bar { flex: none; display: flex; align-items: center; gap: 6px; padding: 6px 8px; border-bottom: 1px solid var(--line-soft); }
.chat-session-bar .n-select { flex: 1; min-width: 0; }
.chat-status { font-size: 10px; padding: 2px 6px; border-radius: 999px; background: #12151a; border: 1px solid var(--line); color: var(--dim); white-space: nowrap; }
.chat-status.running { color: #9fc1e6; border-color: rgba(159, 193, 230, .4); }
.chat-status.error { color: #f0a39d; border-color: rgba(213, 107, 99, .45); }
.chat-status.waiting_user, .chat-status.cancelled { color: var(--accent-2); border-color: rgba(217, 164, 65, .45); }
.chat-status.idle { color: var(--ok); }
.plan-panel {
  flex: none; max-height: 152px; overflow-y: auto; padding: 6px 10px;
  border-bottom: 1px solid var(--line-soft); background: rgba(217, 164, 65, .05);
}
.plan-title { display: flex; align-items: center; gap: 5px; font-size: 10.5px; color: var(--accent-2); font-weight: 600; margin-bottom: 4px; }
.plan-row { display: flex; align-items: center; gap: 6px; font-size: 11px; padding: 2px 0; color: var(--text-soft); }
.plan-dot { width: 7px; height: 7px; border-radius: 50%; background: var(--dim); flex: none; }
.plan-row.in_progress .plan-dot { background: #9fc1e6; box-shadow: 0 0 0 3px rgba(159, 193, 230, .18); }
.plan-row.done .plan-dot { background: var(--ok); }
.plan-row.blocked .plan-dot { background: var(--danger); }
.plan-row.done .plan-text { color: var(--dim); text-decoration: line-through; }
.plan-text { flex: 1; line-height: 1.4; }
.plan-state { font-size: 9.5px; color: var(--dim); flex: none; }
.chat-messages { flex: 1; min-height: 120px; overflow-y: auto; padding: 10px; display: flex; flex-direction: column; gap: 10px; }
.chat-welcome { margin: auto; text-align: center; color: var(--dim); padding: 18px 8px; max-width: 320px; }
.chat-welcome-icon {
  width: 46px; height: 46px; border-radius: 14px; margin: 0 auto 8px;
  display: flex; align-items: center; justify-content: center; background: var(--accent-soft); color: var(--accent-2);
}
.chat-welcome h4 { margin: 0 0 6px; color: var(--text); font-size: 13.5px; }
.chat-welcome p { margin: 0 0 10px; font-size: 11.5px; line-height: 1.65; }
.quick-prompts { display: flex; flex-wrap: wrap; gap: 6px; justify-content: center; }
.quick-prompts button {
  background: #1b1f26; border: 1px solid var(--line); color: var(--text-soft);
  border-radius: 999px; padding: 4px 9px; font-size: 10.5px; cursor: pointer;
}
.quick-prompts button:hover { border-color: var(--accent); color: var(--accent-2); }
.msg { display: flex; gap: 7px; align-items: flex-start; }
.msg-avatar {
  width: 24px; height: 24px; border-radius: 7px; flex: none;
  display: flex; align-items: center; justify-content: center;
  background: #1b1f26; color: var(--dim); border: 1px solid var(--line);
}
.msg-avatar.bot { background: var(--accent-soft); color: var(--accent-2); border-color: rgba(217, 164, 65, .25); }
.msg-avatar.tool { color: #9fc1e6; border-color: rgba(159, 193, 230, .25); }
.msg-body { flex: 1; min-width: 0; }
.msg-meta { display: flex; align-items: center; gap: 6px; font-size: 10.5px; color: var(--dim); margin-bottom: 2px; }
.msg-meta b { color: var(--text-soft); font-weight: 600; }
.msg-content { font-size: 12px; line-height: 1.65; color: var(--text); white-space: pre-wrap; word-break: break-word; }
.msg-content.thought { color: var(--dim); font-size: 11px; font-style: italic; }
.msg-user .msg-content { background: rgba(159, 193, 230, .09); border: 1px solid rgba(159, 193, 230, .16); border-radius: 10px; padding: 7px 9px; }
.msg-system { align-items: flex-start; color: #f0a39d; background: rgba(213, 107, 99, .09); border: 1px solid rgba(213, 107, 99, .22); border-radius: 9px; padding: 7px 9px; font-size: 11.5px; }
.msg-system .msg-content { color: #f0c4c0; font-size: 11.5px; }
.msg-assistant.ask .msg-content { background: rgba(217, 164, 65, .09); border: 1px solid rgba(217, 164, 65, .22); border-radius: 10px; padding: 8px 10px; }
.ask-options { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 7px; }
.ask-options button {
  background: #1b1f26; border: 1px solid var(--line); color: var(--text-soft);
  border-radius: 8px; padding: 4px 9px; font-size: 11px; cursor: pointer;
}
.ask-options button:hover:not(:disabled) { border-color: var(--accent); color: var(--accent-2); }
.tool-args {
  display: block; margin-top: 3px; padding: 4px 7px; border-radius: 6px;
  background: #111419; border: 1px solid var(--line-soft); color: #9fc1e6;
  font-size: 10.5px; font-family: ui-monospace, Consolas, monospace;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis; cursor: pointer;
}
.msg-tool-result { display: block; padding-left: 31px; }
.tool-result-head {
  display: flex; align-items: center; gap: 5px; font-size: 10.5px; color: var(--dim);
  cursor: pointer; padding: 2px 0;
}
.tool-result-head b { color: var(--text-soft); }
.msg-time { font-size: 10px; color: var(--dim); }
.tool-result-body {
  margin: 4px 0 0; padding: 8px; max-height: 220px; overflow: auto;
  background: #0f1216; border: 1px solid var(--line-soft); border-radius: 8px;
  font-size: 10.5px; line-height: 1.5; color: #c8c2b6; white-space: pre-wrap; word-break: break-word;
}
.tool-error-preview { margin-top: 2px; font-size: 11px; color: #f0a39d; white-space: pre-wrap; word-break: break-word; }
.chat-thinking { display: flex; align-items: center; gap: 6px; font-size: 11px; color: #9fc1e6; padding: 2px 4px; }
.spin { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
.chat-error-bar {
  flex: none; display: flex; align-items: center; gap: 8px; padding: 6px 10px;
  border-top: 1px solid rgba(213, 107, 99, .25); background: rgba(213, 107, 99, .08);
  color: #f0a39d; font-size: 11px;
}
.chat-error-bar span { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.chat-usage {
  flex: none; display: flex; align-items: center; gap: 5px; padding: 4px 10px;
  font-size: 10px; color: var(--dim); border-top: 1px solid var(--line-soft); background: rgba(15, 17, 22, .5);
}
.stage-confirm-bar {
  flex: none; display: flex; align-items: center; gap: 8px; padding: 6px 10px;
  border-top: 1px solid rgba(217, 164, 65, .25); background: rgba(217, 164, 65, .09);
  color: var(--accent-2); font-size: 11px; line-height: 1.4;
}
.stage-confirm-bar span { flex: 1; }
.chat-input-wrap { flex: none; padding: 8px 10px 10px; border-top: 1px solid var(--line-soft); background: rgba(17, 20, 25, .7); position: relative; }
.chat-actions { display: flex; align-items: center; justify-content: flex-end; gap: 6px; margin-top: 6px; }
.mention-menu {
  position: relative; flex: none;
  max-height: 170px; overflow-y: auto; padding: 6px; margin-bottom: 6px;
  background: #14171c; border: 1px solid var(--line); border-radius: 10px;
  display: flex; flex-direction: column; gap: 2px;
}
.mention-menu-head {
  position: relative; display: flex; flex-direction: column; gap: 2px; padding: 2px 22px 6px 6px;
  border-bottom: 1px solid var(--line-soft); margin-bottom: 3px;
  font-size: 11px; color: var(--text-soft); font-weight: 600;
}
.mention-menu-tip { font-size: 10px; color: var(--dim); font-weight: 400; }
.mention-close {
  position: absolute; top: 0; right: 2px; background: transparent; border: 0;
  color: var(--dim); font-size: 16px; line-height: 1; cursor: pointer; padding: 0 4px;
}
.mention-close:hover { color: var(--text); }
.mention-empty { padding: 10px 6px; font-size: 11px; color: var(--dim); }
.mention-option {
  display: flex; align-items: center; gap: 8px; width: 100%; text-align: left;
  background: transparent; border: 0; border-radius: 7px; padding: 5px 7px; cursor: pointer;
}
.mention-option:hover { background: var(--accent-soft); }
.mention-token { flex: none; font-size: 11px; font-weight: 600; color: var(--accent-2); }
.mention-hint { flex: 1; font-size: 10.5px; color: var(--dim); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pending-mentions { display: flex; flex-wrap: wrap; gap: 4px; margin-bottom: 6px; }
.msg-diff-actions { margin-top: 6px; }
.msg-mentions { display: flex; flex-wrap: wrap; gap: 4px; margin-bottom: 4px; }
.mention-chip {
  display: inline-flex; align-items: center; gap: 4px; padding: 2px 6px;
  border-radius: 999px; background: var(--accent-soft); border: 1px solid rgba(217, 164, 65, .3);
  color: var(--accent-2); font-size: 10.5px; line-height: 1.4;
}
.mention-chip.small { font-size: 10px; padding: 1px 6px; }
.mention-chip button {
  background: transparent; border: 0; color: inherit; cursor: pointer;
  padding: 0 1px; font-size: 12px; line-height: 1;
}

.modal-form { display: flex; flex-direction: column; gap: 8px; }
.modal-form label { font-size: 11.5px; color: var(--text-soft); margin-top: 4px; }
.form-hint { font-size: 11px; color: var(--dim); line-height: 1.55; }
.modal-actions { display: flex; justify-content: flex-end; gap: 8px; }
.ref-preview-body {
  margin: 0; max-height: 58vh; overflow: auto; white-space: pre-wrap; word-break: break-word;
  font-size: 12px; line-height: 1.6; color: var(--text-soft);
  background: #0f1216; border: 1px solid var(--line-soft); border-radius: 10px; padding: 12px;
}
@media (max-width: 1180px) {
  .editor-grid { grid-template-columns: 210px minmax(0, 1fr) minmax(320px, 360px); }
}
@media (max-width: 900px) {
  .editor-screen { height: auto; min-height: 100vh; overflow: visible; }
  .editor-topbar { position: sticky; top: 0; z-index: 30; }
  .editor-title-wrap { min-width: 0; flex: 1; }
  .editor-subtitle { max-width: 100%; }
  .editor-draft-select { width: 100%; order: 20; }
  .editor-grid { grid-template-columns: 1fr; gap: 10px; }
  .editor-side { max-height: 280px; overflow-y: auto; }
  .editor-main { min-height: 360px; }
  .editor-chat { max-height: 72vh; }
  .code-wrap { min-height: 300px; }
  .chat-messages { max-height: 52vh; }
  .editor-body { padding: 10px; }
}

.tavern-section { display: flex; flex-direction: column; gap: 8px; padding-bottom: 12px; }
.tavern-section + .tavern-section { border-top: 1px solid var(--line); padding-top: 12px; }
.tavern-section h4 { margin: 0; font-size: 13px; }
.tavern-export-row { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
</style>
