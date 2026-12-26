<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { NButton, NCard, NInput, NModal, NSelect } from 'naive-ui'
import { Swords, X } from 'lucide-vue-next'

const props = defineProps({
  show: { type: Boolean, default: false },
  candidates: { type: Array, default: () => [] },
  busy: { type: Boolean, default: false }
})
const emit = defineEmits(['update:show', 'start'])
const { t } = useI18n()

const initiatorId = ref('')
const targetIds = ref([])
const initiatorAllyIds = ref([])
const targetAllyIds = ref([])
const reason = ref('')
const error = ref('')

watch(() => props.show, (show) => {
  if (!show) return
  error.value = ''
  targetIds.value = []
  initiatorAllyIds.value = []
  targetAllyIds.value = []
  reason.value = ''
  const preferred = props.candidates.find(c => c.player) || props.candidates[0]
  initiatorId.value = preferred?.actorId || ''
}, { immediate: true })

watch(() => props.candidates, (list) => {
  if (!props.show) return
  if (!list.some(c => c.actorId === initiatorId.value)) {
    const preferred = list.find(c => c.player) || list[0]
    initiatorId.value = preferred?.actorId || ''
  }
}, { deep: true })

function labelOf(c) {
  const tags = []
  if (c.player) tags.push(t('play.combat.playerTag'))
  if (c.inParty) tags.push(t('play.combat.partyTag'))
  if (c.onScene) tags.push(t('play.combat.onSceneTag'))
  return tags.length ? `${c.name} · ${tags.join(' / ')}` : c.name
}

// 玩家与队伍成员属于同一阵营，不能互相作为目标；其余角色归为对手阵营。
function isPlayerSide(c) {
  return !!(c && (c.player || c.inParty))
}

const initiator = computed(() => props.candidates.find(c => c.actorId === initiatorId.value) || null)
const initiatorPlayerSide = computed(() => isPlayerSide(initiator.value))
const sameSideCandidates = computed(() => props.candidates.filter(c =>
  c.actorId !== initiatorId.value && isPlayerSide(c) === initiatorPlayerSide.value))
const oppositeSideCandidates = computed(() => props.candidates.filter(c =>
  isPlayerSide(c) !== initiatorPlayerSide.value))

const initiatorOptions = computed(() => props.candidates.map(c => ({ label: labelOf(c), value: c.actorId })))
const targetOptions = computed(() => oppositeSideCandidates.value.map(c => ({ label: labelOf(c), value: c.actorId })))
const initiatorAllyOptions = computed(() => sameSideCandidates.value
  .map(c => ({ label: labelOf(c), value: c.actorId })))
const targetAllyOptions = computed(() => oppositeSideCandidates.value
  .filter(c => !targetIds.value.includes(c.actorId))
  .map(c => ({ label: labelOf(c), value: c.actorId })))

function pruneSelections() {
  const validTargets = new Set(targetOptions.value.map(o => o.value))
  targetIds.value = targetIds.value.filter(id => validTargets.has(id))
  const validInitiatorAllies = new Set(initiatorAllyOptions.value.map(o => o.value))
  initiatorAllyIds.value = initiatorAllyIds.value.filter(id => validInitiatorAllies.has(id))
  const validTargetAllies = new Set(targetAllyOptions.value.map(o => o.value))
  targetAllyIds.value = targetAllyIds.value.filter(id => validTargetAllies.has(id))
}

watch(initiatorId, pruneSelections)
watch(targetIds, () => {
  const validTargetAllies = new Set(targetAllyOptions.value.map(o => o.value))
  targetAllyIds.value = targetAllyIds.value.filter(id => validTargetAllies.has(id))
}, { deep: true })

function submit() {
  error.value = ''
  const initiator = initiatorId.value
  if (!initiator) {
    error.value = t('play.combat.noCandidates')
    return
  }
  const targets = [...new Set(targetIds.value)].filter(id => id !== initiator)
  if (!targets.length) {
    error.value = t('play.combat.targetRequired')
    return
  }
  const initiatorAllies = [...new Set(initiatorAllyIds.value)]
    .filter(id => id !== initiator && !targets.includes(id))
  const targetAllies = [...new Set(targetAllyIds.value)]
    .filter(id => id !== initiator && !targets.includes(id) && !initiatorAllies.includes(id))
  emit('start', {
    initiatorId: initiator,
    targetIds: targets,
    initiatorAllyIds: initiatorAllies,
    targetAllyIds: targetAllies,
    reason: reason.value.trim()
  })
}
</script>

<template>
  <NModal :show="show" :mask-closable="!busy" @update:show="v => emit('update:show', v)">
    <NCard class="modal-card" :bordered="false" role="dialog" aria-modal="true">
      <div class="modal-title-row">
        <div class="modal-title">
          <span class="modal-icon"><Swords :size="18" /></span>
          <h2>{{ t('play.combat.startTitle') }}</h2>
        </div>
        <button class="icon-btn" type="button" @click="emit('update:show', false)"><X :size="18" /></button>
      </div>
      <p class="modal-hint">{{ t('play.combat.startHint') }}</p>
      <div v-if="!candidates.length" class="hint">{{ t('play.combat.noCandidates') }}</div>
      <div v-else class="form-grid single combat-start-form">
        <label>{{ t('play.combat.initiator') }}
          <NSelect v-model:value="initiatorId" :options="initiatorOptions" :disabled="busy" />
        </label>
        <label>{{ t('play.combat.startTargets') }}
          <NSelect v-model:value="targetIds" multiple :options="targetOptions" :disabled="busy || !targetOptions.length" />
        </label>
        <p v-if="!targetOptions.length" class="hint">{{ t('play.combat.noValidTargets') }}</p>
        <label>{{ t('play.combat.initiatorAllies') }}
          <NSelect v-model:value="initiatorAllyIds" multiple :options="initiatorAllyOptions" :disabled="busy" />
        </label>
        <label>{{ t('play.combat.targetAllies') }}
          <NSelect v-model:value="targetAllyIds" multiple :options="targetAllyOptions" :disabled="busy" />
        </label>
        <label>{{ t('play.combat.reason') }}
          <NInput v-model:value="reason" :placeholder="t('play.combat.reasonPlaceholder')" :disabled="busy" />
        </label>
      </div>
      <p v-if="error" class="modal-error">{{ error }}</p>
      <div class="modal-actions">
        <NButton secondary :disabled="busy" @click="emit('update:show', false)">{{ t('common.cancel') }}</NButton>
        <NButton type="primary" :loading="busy" :disabled="!candidates.length || !targetOptions.length" @click="submit">
          <template #icon><Swords :size="15" /></template>
          {{ t('play.combat.startSubmit') }}
        </NButton>
      </div>
    </NCard>
  </NModal>
</template>
