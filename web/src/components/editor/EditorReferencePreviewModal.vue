<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { NModal, NButton } from 'naive-ui'

const props = defineProps({
  show: { type: Boolean, default: false },
  name: { type: String, default: '' },
  content: { type: String, default: '' }
})
const emit = defineEmits(['update:show', 'delete'])
const { t } = useI18n()
const showModel = computed({ get: () => props.show, set: (v) => emit('update:show', v) })
</script>
<template>
<!-- 参考资料预览 -->
<NModal v-model:show="showModel" preset="card" :title="`${t('editor.refs.previewTitle')} · ${name}`" style="width: min(760px, 94vw)">
  <pre class="ref-preview-body">{{ content }}</pre>
  <template #footer>
    <div class="modal-actions">
      <NButton type="error" secondary @click="emit('delete')">{{ t('editor.refs.deleteTitle') }}</NButton>
      <NButton @click="showModel = false">{{ t('common.close') }}</NButton>
    </div>
  </template>
</NModal>
</template>

<style scoped>
.modal-actions { display: flex; justify-content: flex-end; gap: 8px; }
.ref-preview-body {
  margin: 0; max-height: 58vh; overflow: auto; white-space: pre-wrap; word-break: break-word;
  font-size: 12px; line-height: 1.6; color: var(--text-soft);
  background: #0f1216; border: 1px solid var(--line-soft); border-radius: 10px; padding: 12px;
}
</style>
