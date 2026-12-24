<script setup>
import { computed, defineAsyncComponent } from 'vue'
import { useI18n } from 'vue-i18n'
import { NAlert, NButton, NTag, NSpin } from 'naive-ui'
import {
  FileText, CircleHelp, Braces, Trash2, Save, Info, CheckCircle2, XCircle, AlertTriangle
} from 'lucide-vue-next'
import { fileHelp } from '../../utils/editorHelpers'

const CodeEditor = defineAsyncComponent(() => import('../CodeEditor.vue'))

const props = defineProps({
  selectedPath: { type: String, default: '' },
  saveStatusText: { type: String, default: '' },
  dirty: { type: Boolean, default: false },
  saveState: { type: String, default: 'idle' },
  fileSaving: { type: Boolean, default: false },
  fileLoading: { type: Boolean, default: false },
  jsonSyntaxError: { type: Object, default: null },
  fileContent: { type: String, default: '' },
  validation: { type: Object, default: null },
  validating: { type: Boolean, default: false },
  draft: { type: Object, default: null },
  errorCount: { type: Number, default: 0 },
  warningCount: { type: Number, default: 0 },
  hasErrors: { type: Boolean, default: false },
  files: { type: Array, default: () => [] }
})
const emit = defineEmits([
  'update:fileContent', 'open-guide', 'format-json', 'delete-file', 'save-file', 'validate', 'open-file'
])
const { t } = useI18n()

const contentModel = computed({
  get: () => props.fileContent,
  set: (value) => emit('update:fileContent', value)
})
const selectedFileHelp = computed(() => fileHelp(props.selectedPath, t))
</script>

<template>
  <main class="editor-main">
    <div class="file-toolbar">
      <div class="file-title">
        <FileText :size="14" />
        <span>{{ selectedPath || t('editor.noFile') }}</span>
        <span v-if="saveStatusText" class="save-status" :class="{ dirty, error: saveState === 'error' }">{{ saveStatusText }}</span>
      </div>
      <span class="spacer"></span>
      <NButton size="tiny" secondary @click="emit('open-guide')">
        <template #icon><CircleHelp :size="12" /></template>
        {{ t('editor.guideButton') }}
      </NButton>
      <NButton v-if="selectedPath?.endsWith('.json')" size="tiny" secondary @click="emit('format-json')">
        <template #icon><Braces :size="12" /></template>
        {{ t('editor.formatJson') }}
      </NButton>
      <NButton v-if="selectedPath && selectedPath !== 'scenario.json'" size="tiny" secondary type="error" @click="emit('delete-file', selectedPath)">
        <template #icon><Trash2 :size="12" /></template>
        {{ t('editor.deleteFile') }}
      </NButton>
      <NButton size="tiny" type="primary" :disabled="!selectedPath || !dirty || fileSaving" :loading="fileSaving" @click="emit('save-file')">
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
        v-model="contentModel"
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
        <NButton size="tiny" secondary :loading="validating" @click="emit('validate')">{{ t('editor.validate') }}</NButton>
      </div>
      <div v-if="validation" class="validation-lists">
        <div v-if="validation.errors?.length" class="issue-group errors">
          <div v-for="(issue, idx) in validation.errors.slice(0, 50)" :key="'e' + idx" class="issue-row">
            <XCircle :size="12" />
            <span class="issue-path" :title="issue.field">{{ issue.path }}<template v-if="issue.field"> · {{ issue.field }}</template></span>
            <span class="issue-msg">{{ issue.message }}</span>
            <button v-if="issue.path && files.some(f => f.path === issue.path)" class="link-btn" @click="emit('open-file', issue.path)">{{ t('editor.open') }}</button>
          </div>
        </div>
        <div v-if="validation.warnings?.length" class="issue-group warnings">
          <div v-for="(issue, idx) in validation.warnings.slice(0, 40)" :key="'w' + idx" class="issue-row">
            <AlertTriangle :size="12" />
            <span class="issue-path" :title="issue.field">{{ issue.path }}<template v-if="issue.field"> · {{ issue.field }}</template></span>
            <span class="issue-msg">{{ issue.message }}</span>
            <button v-if="issue.path && files.some(f => f.path === issue.path)" class="link-btn" @click="emit('open-file', issue.path)">{{ t('editor.open') }}</button>
          </div>
        </div>
        <div v-if="validation.valid && !validation.warnings?.length" class="all-good"><CheckCircle2 :size="14" /> {{ t('editor.validationClean') }}</div>
      </div>
      <div v-else class="side-empty validation-idle">{{ t('editor.validationHint') }}</div>
    </div>
  </main>
</template>

<style scoped>
.editor-main {
  min-height: 0; display: flex; flex-direction: column;
  border: 1px solid var(--line); border-radius: 14px;
  background: rgba(23, 26, 32, .92); overflow: hidden;
}
.file-toolbar {
  flex: none; display: flex; align-items: center; gap: 6px; padding: 8px 10px;
  border-bottom: 1px solid var(--line-soft); background: rgba(17, 20, 25, .6);
}
.file-title { display: flex; align-items: center; gap: 6px; font-size: 12px; color: var(--text-soft); overflow: hidden; }
.file-title span:first-of-type { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.save-status { font-size: 10px; color: var(--dim); white-space: nowrap; }
.save-status.dirty { color: var(--accent-2); }
.save-status.error { color: var(--danger); }
.file-help {
  flex: none; display: flex; align-items: flex-start; gap: 7px; padding: 6px 10px;
  border-bottom: 1px solid var(--line-soft); background: rgba(126, 168, 216, .08);
  color: var(--text-soft); font-size: 11.5px; line-height: 1.55;
}
.file-help svg { flex: none; margin-top: 2px; color: #9fc1e6; }
.file-help b { color: var(--text); font-weight: 600; }
.code-wrap { flex: 1; min-height: 160px; display: flex; flex-direction: column; position: relative; }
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
.side-empty { font-size: 11px; color: var(--dim); padding: 6px 4px; line-height: 1.5; }
@media (max-width: 900px) {
  .editor-main { min-height: 360px; }
  .code-wrap { min-height: 300px; }
}
</style>
