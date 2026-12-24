<script setup>
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  Plus, FileText, RefreshCw, Upload, BookOpen, Paperclip, Trash2, History,
  Eye, RotateCcw, Folder, FolderOpen, ChevronDown, ChevronRight
} from 'lucide-vue-next'
import { draftValidationLabel, fileHelp, formatBytes as fmtBytes } from '../../utils/editorHelpers'

defineProps({
  drafts: { type: Array, default: () => [] },
  draftId: { type: String, default: '' },
  files: { type: Array, default: () => [] },
  fileTreeRows: { type: Array, default: () => [] },
  selectedPath: { type: String, default: '' },
  references: { type: Array, default: () => [] },
  refUploading: { type: Boolean, default: false },
  revisions: { type: Object, default: () => ({ currentRevision: 0, revisions: [] }) },
  currentRevision: { type: Number, default: 0 }
})
const emit = defineEmits([
  'select-draft', 'publish-draft', 'delete-draft', 'new-draft', 'refresh-files',
  'open-scaffold', 'split-world', 'open-tavern', 'toggle-folder', 'open-file',
  'upload-references', 'open-reference', 'delete-reference', 'open-revision-diff', 'restore-revision'
])
const { t } = useI18n()

const refDrag = ref(false)
const refInput = ref(null)

function triggerRefUpload() {
  refInput.value?.click()
}

function onRefInput(e) {
  emit('upload-references', e.target.files)
  e.target.value = ''
}

function onRefDrop(e) {
  refDrag.value = false
  emit('upload-references', e.dataTransfer?.files)
}
</script>

<template>
        <aside class="editor-side">
          <div class="side-section drafts-section">
            <div class="side-head">
              <span><BookOpen :size="13" /> {{ t('editor.drafts') }}</span>
              <span class="side-head-actions">
                <span class="count-chip">{{ drafts.length }}</span>
                <button class="icon-btn" :title="t('editor.newDraft')" @click="emit('new-draft')"><Plus :size="12" /></button>
              </span>
            </div>
            <div class="draft-list">
              <div v-for="d in drafts" :key="d.draftId" class="draft-row" :class="{ active: d.draftId === draftId }">
                <button class="draft-main" :title="d.name || d.draftId" @click="emit('select-draft', d.draftId)">
                  <span class="draft-name">{{ d.name || d.draftId }}</span>
                  <span class="draft-meta">rev {{ d.revision }} · {{ draftValidationLabel(d, t) }}</span>
                </button>
                <button class="icon-btn" :title="t('editor.publish')" @click="emit('publish-draft', d)"><Upload :size="12" /></button>
                <button class="icon-btn danger" :title="t('editor.deleteDraftTitle')" @click="emit('delete-draft', d.draftId)"><Trash2 :size="12" /></button>
              </div>
              <div v-if="!drafts.length" class="side-empty">{{ t('editor.noDrafts') }}</div>
            </div>
          </div>
          <div class="side-section">
            <div class="side-head">
              <span><FileText :size="13" /> {{ t('editor.files') }}</span>
              <span class="side-head-actions">
                <span class="count-chip">{{ files.length }}</span>
                <button class="icon-btn" :title="t('editor.refreshFiles')" @click="emit('refresh-files')"><RefreshCw :size="12" /></button>
              </span>
            </div>
            <div class="scaffold-bar">
              <button @click="emit('open-scaffold', 'region')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.region') }}</button>
              <button @click="emit('open-scaffold', 'faction')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.faction') }}</button>
              <button @click="emit('open-scaffold', 'item')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.item') }}</button>
              <button @click="emit('open-scaffold', 'template')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.template') }}</button>
              <button @click="emit('open-scaffold', 'prompt')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.prompt') }}</button>
              <button @click="emit('open-scaffold', 'character')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.character') }}</button>
              <button @click="emit('open-scaffold', 'arc')"><Plus :size="10" /> {{ t('editor.scaffold.buttons.arc') }}</button>
            </div>
            <div class="scaffold-bar">
              <button type="button" :title="t('editor.splitWorld.confirm')" @click="emit('split-world')"><FolderOpen :size="10" /> {{ t('editor.splitWorld.button') }}</button>
              <button type="button" :title="t('editor.tavern.title')" @click="emit('open-tavern')"><BookOpen :size="10" /> {{ t('editor.tavern.button') }}</button>
            </div>
            <div class="file-tree">
              <template v-for="row in fileTreeRows" :key="`${row.type}:${row.path}`">
                <button
                  v-if="row.type === 'folder'"
                  class="file-row folder-row"
                  :style="{ paddingLeft: `${6 + row.depth * 12}px` }"
                  :title="row.path"
                  @click="emit('toggle-folder', row.path)"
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
                  :title="`${row.path}\n${fileHelp(row.path, t)}`"
                  @click="emit('open-file', row.path)"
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
                <button class="ref-name" :title="r.name" @click="emit('open-reference', r.name)"><Paperclip :size="11" /> {{ r.name }}</button>
                <span class="file-size">{{ fmtBytes(r.size) }}</span>
                <button class="icon-btn danger" :title="t('editor.refs.deleteTitle')" @click="emit('delete-reference', r.name)"><Trash2 :size="12" /></button>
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
                  @click="emit('open-revision-diff', r.revision)"
                ><Eye :size="12" /></button>
                <button
                  v-if="r.revision !== currentRevision"
                  class="icon-btn"
                  :title="t('editor.restore')"
                  @click="emit('restore-revision', r.revision)"
                ><RotateCcw :size="12" /></button>
              </div>
            </div>
          </div>
        </aside>
</template>

<style scoped>
.editor-side {
  min-height: 0; display: flex; flex-direction: column;
  border: 1px solid var(--line); border-radius: 14px;
  background: rgba(23, 26, 32, .92);
  overflow-y: auto; padding: 10px; gap: 10px;
}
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
@media (max-width: 900px) {
  .editor-side { max-height: 280px; overflow-y: auto; }
}
</style>
