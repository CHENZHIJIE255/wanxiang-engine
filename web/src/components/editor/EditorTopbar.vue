<script setup>
import { useI18n } from 'vue-i18n'
import { NButton, NSelect } from 'naive-ui'
import {
  ArrowLeft, RefreshCw, Plus, CheckCircle2, Play, Upload, Trash2, Sparkles
} from 'lucide-vue-next'
import LanguageSwitch from '../LanguageSwitch.vue'

defineProps({
  draft: { type: Object, default: null },
  drafts: { type: Array, default: () => [] },
  draftId: { type: String, default: '' },
  currentRevision: { type: Number, default: 0 },
  validating: { type: Boolean, default: false },
  previewing: { type: Boolean, default: false },
  publishing: { type: Boolean, default: false }
})
const emit = defineEmits([
  'portal', 'select-draft', 'refresh-drafts', 'new-draft',
  'validate', 'preview', 'publish', 'delete-draft'
])
const { t } = useI18n()
</script>

<template>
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
        @update:value="v => emit('select-draft', v)"
      />
    </div>
    <span class="spacer"></span>
    <LanguageSwitch />
    <NButton size="small" secondary @click="emit('refresh-drafts')">
      <template #icon><RefreshCw :size="14" /></template>
      {{ t('editor.refresh') }}
    </NButton>
    <NButton size="small" secondary @click="emit('new-draft')">
      <template #icon><Plus :size="14" /></template>
      {{ t('editor.newDraft') }}
    </NButton>
    <template v-if="draft">
      <NButton size="small" :disabled="validating" :loading="validating" @click="emit('validate')">
        <template #icon><CheckCircle2 :size="14" /></template>
        {{ t('editor.validate') }}
      </NButton>
      <NButton size="small" type="primary" :loading="previewing" @click="emit('preview')">
        <template #icon><Play :size="14" /></template>
        {{ t('editor.preview') }}
      </NButton>
      <NButton size="small" type="primary" :loading="publishing" @click="emit('publish')">
        <template #icon><Upload :size="14" /></template>
        {{ t('editor.publish') }}
      </NButton>
      <NButton size="small" type="error" secondary @click="emit('delete-draft', draftId)">
        <template #icon><Trash2 :size="14" /></template>
        {{ t('editor.deleteDraft') }}
      </NButton>
    </template>
  </header>
</template>

<style scoped>
.editor-topbar { flex: none; gap: 8px; }
.editor-title-wrap { display: flex; flex-direction: column; line-height: 1.2; min-width: 140px; }
.editor-title { font-size: 13px; font-weight: 700; color: var(--text); }
.editor-subtitle { font-size: 11px; color: var(--dim); max-width: 280px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.editor-draft-select { width: 200px; }
@media (max-width: 900px) {
  .editor-topbar { position: sticky; top: 0; z-index: 30; }
  .editor-title-wrap { min-width: 0; flex: 1; }
  .editor-subtitle { max-width: 100%; }
  .editor-draft-select { width: 100%; order: 20; }
}
</style>
