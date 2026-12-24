<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { NModal, NButton, NInput, NSelect } from 'naive-ui'

const props = defineProps({
  show: { type: Boolean, default: false },
  createForm: { type: Object, required: true },
  creating: { type: Boolean, default: false },
  libraryScenarios: { type: Array, default: () => [] }
})
const emit = defineEmits(['update:show', 'submit'])
const { t } = useI18n()
const showModel = computed({
  get: () => props.show,
  set: (value) => emit('update:show', value)
})
const createModeOptions = computed(() => [
  { label: t('editor.create.blank'), value: 'blank' },
  { label: t('editor.create.copy'), value: 'copy' }
])
const languageOptions = computed(() => [
  { label: t('editor.langZh'), value: 'zh-CN' },
  { label: t('editor.langEn'), value: 'en' }
])
const sourceOptions = computed(() =>
  props.libraryScenarios.map(s => ({ label: `${s.name || s.id} (${s.id})`, value: s.id }))
)
</script>
<template>
<!-- 新建草稿 -->
<NModal v-model:show="showModel" preset="card" :title="t('editor.create.title')" style="width: min(520px, 92vw)">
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
      <NButton @click="showModel = false">{{ t('common.cancel') }}</NButton>
      <NButton type="primary" :loading="creating" @click="emit('submit')">{{ t('common.confirm') }}</NButton>
    </div>
  </template>
</NModal>
</template>

<style scoped>
.modal-form { display: flex; flex-direction: column; gap: 8px; }
.modal-form label { font-size: 11.5px; color: var(--text-soft); margin-top: 4px; }
.form-hint { font-size: 11px; color: var(--dim); line-height: 1.55; }
.modal-actions { display: flex; justify-content: flex-end; gap: 8px; }
</style>
