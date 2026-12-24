<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { NModal, NButton, NInput, NAlert } from 'naive-ui'

const props = defineProps({
  show: { type: Boolean, default: false },
  publishForm: { type: Object, required: true },
  publishing: { type: Boolean, default: false }
})
const emit = defineEmits(['update:show', 'submit'])
const { t } = useI18n()
const showModel = computed({
  get: () => props.show,
  set: (value) => emit('update:show', value)
})
</script>
<template>
<!-- 发布为新剧本 -->
<NModal v-model:show="showModel" preset="card" :title="t('editor.publishTitle')" style="width: min(520px, 92vw)">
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
      <NButton @click="showModel = false">{{ t('common.cancel') }}</NButton>
      <NButton type="primary" :loading="publishing" @click="emit('submit')">{{ t('editor.publishConfirm') }}</NButton>
    </div>
  </template>
</NModal>
</template>

<style scoped>
.modal-form { display: flex; flex-direction: column; gap: 8px; }
.modal-form label { font-size: 11.5px; color: var(--text-soft); margin-top: 4px; }
.form-hint { font-size: 11px; color: var(--dim); line-height: 1.55; }
.modal-actions { display: flex; justify-content: flex-end; gap: 8px; }
.check-row { display: flex !important; align-items: center; gap: 6px; cursor: pointer; color: var(--text-soft); font-size: 11.5px; }
.check-row input { accent-color: #d9a441; }
</style>
