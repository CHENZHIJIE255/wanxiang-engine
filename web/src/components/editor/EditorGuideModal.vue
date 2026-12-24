<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { NModal, NButton, NTag } from 'naive-ui'

const props = defineProps({
  show: { type: Boolean, default: false },
  guideItems: { type: Array, default: () => [] }
})
const emit = defineEmits(['update:show'])
const { t } = useI18n()
const showModel = computed({
  get: () => props.show,
  set: (value) => emit('update:show', value)
})
</script>
<template>
<!-- 剧本文件说明 -->
<NModal v-model:show="showModel" preset="card" :title="t('editor.guide.title')" style="width: min(780px, 94vw)">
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
      <NButton type="primary" @click="showModel = false">{{ t('common.close') }}</NButton>
    </div>
  </template>
</NModal>
</template>

<style scoped>
.guide-intro { font-size: 12px; color: var(--text-soft); line-height: 1.65; margin-bottom: 10px; }
.guide-list { display: flex; flex-direction: column; gap: 8px; max-height: 62vh; overflow-y: auto; padding-right: 4px; }
.guide-item { border: 1px solid var(--line-soft); border-radius: 9px; padding: 8px 10px; background: rgba(15, 17, 22, .45); }
.guide-file { display: flex; align-items: center; gap: 8px; margin-bottom: 4px; }
.guide-file code { font-family: ui-monospace, Consolas, monospace; font-size: 11.5px; color: var(--accent-2); }
.guide-desc { font-size: 11.5px; color: var(--text-soft); line-height: 1.6; }
.modal-actions { display: flex; justify-content: flex-end; gap: 8px; }
</style>
