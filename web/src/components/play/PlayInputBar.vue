<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { NButton, NInput } from 'naive-ui'
import { ChevronRight, Send, Swords } from 'lucide-vue-next'

const props = defineProps({
  inputText: { type: String, default: '' },
  inputDisabled: { type: Boolean, default: false },
  busy: { type: Boolean, default: false },
  finished: { type: Boolean, default: false },
  options: { type: Array, default: () => [] },
  privateTargetOptions: { type: Array, default: () => [] },
  proposalBusy: { type: Boolean, default: false },
  proposalComposeOpen: { type: Boolean, default: false },
  privateComposeOpen: { type: Boolean, default: false }
})
const emit = defineEmits(['update:inputText', 'send', 'inputKeydown', 'toggleProposal', 'togglePrivate', 'startCombat'])
const { t } = useI18n()

const inputTextModel = computed({
  get: () => props.inputText,
  set: (value) => emit('update:inputText', value)
})

function optionKindLabel(kind) {
  const key = `play.optionKinds.${kind}`
  const label = t(key)
  return label === key ? (kind || '') : label
}
</script>

<template>
  <div class="play-input-area">
            <div v-if="options.length" class="options-row">
              <button
                v-for="(o, idx) in options"
                :key="idx"
                type="button"
                class="option-chip"
                :disabled="busy || finished"
                @click="emit('send', o.text)"
              >
                <span class="option-kind">{{ optionKindLabel(o.kind) }}</span>
                <span>{{ o.text }}</span>
                <ChevronRight :size="14" class="option-arrow" />
              </button>
            </div>
            <div class="input-row">
              <NInput
                v-model:value="inputTextModel"
                type="textarea"
                :autosize="{ minRows: 1, maxRows: 4 }"
                :placeholder="t('play.inputPlaceholder')"
                :disabled="inputDisabled"
                @keydown="e => emit('inputKeydown', e)"
              />
              <NButton
                v-if="privateTargetOptions.length && !finished"
                secondary
                size="large"
                :disabled="busy || proposalBusy"
                @click="emit('toggleProposal')"
              >
                {{ t('play.goals.propose') }}
              </NButton>
              <NButton
                v-if="privateTargetOptions.length && !finished"
                secondary
                size="large"
                :disabled="busy || proposalBusy"
                @click="emit('togglePrivate')"
              >
                {{ t('play.privateMessages.compose') }}
              </NButton>
              <NButton
                v-if="!finished"
                secondary
                size="large"
                :disabled="busy"
                @click="emit('startCombat')"
              >
                <template #icon><Swords :size="15" /></template>
                {{ t('play.combat.startButton') }}
              </NButton>
              <NButton
                type="primary"
                size="large"
                :loading="busy"
                :disabled="inputDisabled || !inputText.trim()"
                @click="emit('send')"
              >
                <template #icon><Send :size="16" /></template>
                {{ t('play.send') }}
              </NButton>
            </div>
  </div>
</template>
