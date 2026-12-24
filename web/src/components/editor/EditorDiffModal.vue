<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { NModal, NButton, NTag, NSpin } from 'naive-ui'

const props = defineProps({
  show: { type: Boolean, default: false },
  diffTitle: { type: String, default: '' },
  diffLoading: { type: Boolean, default: false },
  diffError: { type: String, default: '' },
  diffData: { type: Object, default: null }
})
const emit = defineEmits(['update:show'])
const { t } = useI18n()
const showModel = computed({
  get: () => props.show,
  set: (value) => emit('update:show', value)
})
</script>
<template>
<!-- 修订差异对比 -->
<NModal v-model:show="showModel" preset="card" :title="diffTitle" style="width: min(920px, 96vw)">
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
      <NButton @click="showModel = false">{{ t('common.close') }}</NButton>
    </div>
  </template>
</NModal>
</template>

<style scoped>
.diff-meta { color: var(--text-soft); font-size: 12px; margin-bottom: 10px; }
.diff-loading { padding: 30px 0; text-align: center; }
.diff-body { display: flex; flex-direction: column; gap: 12px; max-height: 62vh; overflow-y: auto; padding-right: 4px; }
.diff-file { border: 1px solid var(--line-soft); border-radius: 10px; overflow: hidden; background: rgba(13, 15, 19, .55); }
.diff-file-head {
  display: flex; align-items: center; gap: 8px; flex-wrap: wrap;
  padding: 8px 10px; background: rgba(28, 32, 39, .9); border-bottom: 1px solid var(--line-soft);
  font-size: 12px;
}
.diff-file-head code { color: var(--accent-2); font-size: 12px; }
.diff-stat { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 11.5px; }
.diff-stat.add { color: #86c78f; }
.diff-stat.del { color: #e58d86; }
.diff-truncated { color: var(--dim); font-size: 11px; }
.diff-lines { overflow-x: auto; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; line-height: 1.6; }
.diff-line { display: flex; min-width: max-content; padding: 0 8px; white-space: pre; }
.diff-line.add { background: rgba(111, 179, 122, .13); color: #b7e3bd; }
.diff-line.del { background: rgba(213, 107, 99, .13); color: #f0b3ad; }
.diff-line.same { color: var(--text-soft); }
.diff-no { width: 38px; flex: none; text-align: right; padding-right: 8px; color: #5f6672; user-select: none; }
.diff-sign { width: 14px; flex: none; user-select: none; }
.diff-text { white-space: pre; }
.modal-actions { display: flex; justify-content: flex-end; gap: 8px; }
</style>
