<script setup>
import { useI18n } from 'vue-i18n'
import { NButton, NTag } from 'naive-ui'
import {
  ArrowLeft, Compass, Eye, Sparkles, Save, UserRoundPen, Download, RotateCcw
} from 'lucide-vue-next'
import LanguageSwitch from '../LanguageSwitch.vue'

defineProps({
  meta: { type: Object, default: () => ({ name: '' }) },
  clockText: { type: String, default: '' },
  turnNo: { type: Number, default: 0 },
  previewInfo: { type: Object, default: () => ({ preview: false }) },
  llmLabel: { type: String, default: '' },
  busy: { type: Boolean, default: false },
  inCombat: { type: Boolean, default: false }
})
const emit = defineEmits(['portal', 'exit-preview', 'open-save', 'open-player-card', 'confirm-reset'])
const { t } = useI18n()
</script>

<template>
    <header class="topbar play-topbar">
      <NButton quaternary size="small" class="back-btn" @click="emit('portal')">
        <template #icon><ArrowLeft :size="16" /></template>
        {{ t('play.backPortal') }}
      </NButton>
      <div class="brand-mark small"><Compass :size="16" /></div>
      <div class="play-title-wrap">
        <h1 class="scenario-title">{{ meta.name || t('play.defaultTitle') }}</h1>
        <span v-if="clockText" class="meta-text">{{ clockText }} · {{ t('play.status.turn') }} {{ turnNo }}</span>
        <NTag v-if="inCombat" size="small" type="error" round :bordered="false">{{ t('play.combat.badge') }}</NTag>
      </div>
      <span class="spacer"></span>
      <template v-if="previewInfo?.preview">
        <NTag size="small" type="warning" round :bordered="false" class="preview-tag">
          <template #icon><Eye :size="12" /></template>
          {{ t('play.previewBadge') }}
        </NTag>
        <NButton size="small" type="warning" secondary @click="emit('exit-preview')">
          {{ t('play.exitPreview') }}
        </NButton>
      </template>
      <LanguageSwitch />
      <NTag v-if="llmLabel" size="small" round :bordered="false" class="llm-tag">
        <template #icon><Sparkles :size="12" /></template>
        {{ llmLabel }}
      </NTag>
      <NButton size="small" secondary :disabled="busy" @click="emit('open-save')">
        <template #icon><Save :size="14" /></template>
        {{ t('play.saveSlots') }}
      </NButton>
      <NButton size="small" secondary :disabled="busy" @click="emit('open-player-card')">
        <template #icon><UserRoundPen :size="14" /></template>
        {{ t('play.customProtagonist') }}
      </NButton>
      <a
        class="ghost-link"
        :class="{ disabled: busy }"
        :href="busy ? undefined : '/api/scenario/export'"
        :download="busy ? undefined : ''"
        :aria-disabled="busy ? 'true' : 'false'"
      >
        <Download :size="14" /> {{ t('play.exportScenario') }}
      </a>
      <NButton size="small" secondary :disabled="busy" @click="emit('confirm-reset')">
        <template #icon><RotateCcw :size="14" /></template>
        {{ t('play.resetGame') }}
      </NButton>
    </header>
</template>
