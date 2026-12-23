<script setup>
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { NModal, NCard, NInputNumber, NButton } from 'naive-ui'
import { History, RotateCcw, X } from 'lucide-vue-next'
import { postJson } from '../api'

const props = defineProps({
  show: { type: Boolean, default: false },
  currentTurn: { type: Number, default: 0 },
  available: { type: Number, default: 0 }
})
const emit = defineEmits(['update:show', 'confirmed'])
const { t } = useI18n()

const steps = ref(1)
const error = ref('')
const busy = ref(false)

watch(() => props.show, (v) => {
  if (v) {
    steps.value = 1
    error.value = ''
  }
})

async function confirm() {
  const n = Number(steps.value)
  if (!Number.isInteger(n) || n < 1 || n > props.available) {
    error.value = t('play.rollbackModal.invalidSteps', { avail: props.available })
    return
  }
  busy.value = true
  error.value = ''
  try {
    const r = await postJson('/api/rollback', { steps: n })
    emit('update:show', false)
    emit('confirmed', { steps: n, result: r })
  } catch (e) {
    error.value = t('play.rollbackModal.failed', { msg: e.message })
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <NModal :show="show" @update:show="v => emit('update:show', v)" :mask-closable="!busy">
    <NCard class="modal-card small" :bordered="false" role="dialog" aria-modal="true">
      <div class="modal-title-row">
        <div class="modal-title">
          <span class="modal-icon"><History :size="18" /></span>
          <h2>{{ t('play.rollbackModal.title') }}</h2>
        </div>
        <button class="icon-btn" type="button" @click="emit('update:show', false)"><X :size="18" /></button>
      </div>
      <p class="modal-hint">{{ t('play.rollbackModal.currentHint', { turn: currentTurn, avail: available }) }}</p>
      <div class="form-grid single">
        <label>{{ t('play.rollbackModal.steps') }}
          <NInputNumber v-model:value="steps" :min="1" :max="available" :step="1" show-button />
        </label>
      </div>
      <p v-if="error" class="modal-error">{{ error }}</p>
      <div class="modal-actions">
        <NButton secondary @click="emit('update:show', false)">{{ t('common.cancel') }}</NButton>
        <NButton type="primary" :loading="busy" @click="confirm">
          <template #icon><RotateCcw :size="15" /></template>
          {{ t('play.rollbackModal.confirm') }}
        </NButton>
      </div>
    </NCard>
  </NModal>
</template>
