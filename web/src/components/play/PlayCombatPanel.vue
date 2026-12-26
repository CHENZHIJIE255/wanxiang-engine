<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { NAlert, NButton, NInput, NSelect, NTag } from 'naive-ui'
import { ChevronRight, Flag, Heart, Play, Sparkles, Swords, UserPlus } from 'lucide-vue-next'
import {
  activeCombatantId,
  combatantName,
  combatLogKindKey,
  groupCombatantsBySide,
  isCombatantActive
} from '../../utils/combatHelpers'

const props = defineProps({
  combat: { type: Object, default: null },
  legal: { type: Object, default: null },
  candidates: { type: Array, default: () => [] },
  busy: { type: Boolean, default: false },
  error: { type: String, default: '' },
  canFinish: { type: Boolean, default: false }
})
const emit = defineEmits(['action', 'ai-action', 'join', 'finish'])
const { t } = useI18n()

const selectedActionId = ref('')
const selectedTargetId = ref('')
const actionReason = ref('')
const joinOpen = ref(false)
const joinActorId = ref('')
const joinSide = ref('')
const logEl = ref(null)

const actionList = computed(() => (Array.isArray(props.legal?.actions) ? props.legal.actions : []))
const activeActorId = computed(() => props.legal?.actorId || activeCombatantId(props.combat))
const sides = computed(() => groupCombatantsBySide(props.combat))
const selectedAction = computed(() => actionList.value.find(a => a.actionId === selectedActionId.value) || null)

const joinCandidateOptions = computed(() => {
  const participantIds = new Set((props.combat?.combatants || []).map(c => c?.actorId).filter(Boolean))
  return (props.candidates || [])
    .filter(c => c?.actorId && !participantIds.has(c.actorId))
    .map(c => ({ label: candidateLabel(c), value: c.actorId }))
})

watch(actionList, (list) => {
  if (!list.some(a => a.actionId === selectedActionId.value)) {
    selectedActionId.value = list[0]?.actionId || ''
  }
}, { immediate: true, deep: true })

watch(selectedAction, (action) => {
  if (action?.targetMode === 'SINGLE_OPPONENT') {
    const targets = action.legalTargetIds || []
    if (!targets.includes(selectedTargetId.value)) selectedTargetId.value = targets[0] || ''
  } else {
    selectedTargetId.value = ''
  }
}, { immediate: true })

watch(() => props.combat?.log?.length, async () => {
  await nextTick()
  if (logEl.value) logEl.value.scrollTop = logEl.value.scrollHeight
})

watch(() => props.combat?.revision, (next, prev) => {
  if (next !== prev && joinOpen.value && String(joinActorId.value || '').trim() && joinSide.value.trim()) {
    joinOpen.value = false
    joinActorId.value = ''
    joinSide.value = ''
  }
})

const canExecute = computed(() => {
  if (props.busy || !selectedAction.value) return false
  if (selectedAction.value.targetMode === 'SINGLE_OPPONENT') return !!selectedTargetId.value
  return true
})

function selectAction(action) {
  if (props.busy) return
  selectedActionId.value = action.actionId
}

function selectTarget(targetId) {
  if (props.busy) return
  selectedTargetId.value = targetId
}

function toggleJoin() {
  if (props.busy) return
  joinOpen.value = !joinOpen.value
}

function executeAction() {
  if (!canExecute.value) return
  const action = selectedAction.value
  const targetIds = action.targetMode === 'SINGLE_OPPONENT' && selectedTargetId.value ? [selectedTargetId.value] : []
  emit('action', { actionId: action.actionId, targetIds, reason: actionReason.value.trim() })
  actionReason.value = ''
}

function submitJoin() {
  const actorId = String(joinActorId.value || '').trim()
  const side = joinSide.value.trim()
  if (props.busy || !actorId || !side) return
  emit('join', { actorId, side })
}

function hpPercent(c) {
  if (!c || !c.maxHp) return 0
  return Math.max(0, Math.min(100, Math.round((Number(c.currentHp || 0) / Number(c.maxHp)) * 100)))
}

function kindLabel(kind) {
  const key = `play.combat.logKinds.${combatLogKindKey(kind)}`
  const label = t(key)
  return label === key ? (kind || '') : label
}

function targetModeLabel(mode) {
  const key = `play.combat.targetModes.${String(mode || '').toLowerCase()}`
  const label = t(key)
  return label === key ? (mode || '') : label
}

function actorName(actorId) {
  return combatantName(props.combat, actorId)
}

function candidateLabel(c) {
  const tags = []
  if (c.player) tags.push(t('play.combat.playerTag'))
  if (c.inParty) tags.push(t('play.combat.partyTag'))
  if (c.onScene) tags.push(t('play.combat.onSceneTag'))
  return tags.length ? `${c.name} · ${tags.join(' / ')}` : c.name
}

function targetNames(entry) {
  if (entry?.intent?.targetIds?.length) {
    return entry.intent.targetIds.map(actorName).join('、')
  }
  if (!entry?.targetId) return ''
  return String(entry.targetId).split(',').map(s => actorName(s.trim())).filter(Boolean).join('、')
}

function logActors(entry) {
  if (!entry?.actorId) return ''
  const actor = actorName(entry.actorId)
  const targets = targetNames(entry)
  if (!targets || targets === actor) return actor
  return `${actor} → ${targets}`
}

function logDescription(entry) {
  if (!entry) return ''
  if (entry.kind === 'ACTION') {
    const name = entry.intent?.actionName || entry.detail || entry.intent?.actionId || ''
    const reason = entry.intent?.reason ? `（${entry.intent.reason}）` : ''
    return `${name}${reason}`
  }
  if (entry.kind === 'CHECK') {
    if (entry.check) {
      const label = entry.check.success ? t('play.combat.checkSuccess') : t('play.combat.checkFailure')
      return `${label} ${entry.check.total}/${entry.check.dc}`
    }
    return entry.detail || ''
  }
  return entry.detail || ''
}

function showLogAmount(entry) {
  return entry && (entry.kind === 'DAMAGE' || entry.kind === 'HEAL') && Number(entry.amount || 0) > 0
}
</script>

<template>
  <section class="story-panel combat-panel">
    <div ref="logEl" class="combat-scroll">
      <header class="combat-header">
        <div class="combat-title-row">
          <div class="combat-title">
            <Swords :size="18" />
            <h2>{{ t('play.combat.title') }}</h2>
          </div>
          <div class="combat-meta">
            <NTag size="small" :bordered="false" type="warning">{{ t('play.combat.round', { round: combat?.roundNo ?? 0 }) }}</NTag>
            <NTag size="small" :bordered="false">{{ t('play.combat.encounter', { id: combat?.encounterId || '—' }) }}</NTag>
            <NTag size="small" :bordered="false">{{ t('play.combat.revision', { rev: combat?.revision ?? 0 }) }}</NTag>
          </div>
        </div>
        <div v-if="activeActorId" class="combat-active-line">
          <span class="pulse-dot"></span>
          {{ t('play.combat.activeActor') }}：<b>{{ actorName(activeActorId) }}</b>
          <span v-if="activeActorId !== actorName(activeActorId)" class="combat-actor-id">({{ activeActorId }})</span>
        </div>
      </header>

      <div class="combat-sides">
        <div v-for="group in sides" :key="group.side" class="combat-side">
          <div class="combat-side-title">{{ group.side || t('play.combat.unknownSide') }}</div>
          <div class="combatant-list">
            <div
              v-for="c in group.combatants"
              :key="c.actorId"
              class="combatant-card"
              :class="{
                active: c.actorId === activeActorId,
                inactive: !isCombatantActive(c)
              }"
            >
              <div class="combatant-head">
                <div class="combatant-name">
                  <b>{{ c.name || c.actorId }}</b>
                  <span class="combat-actor-id">{{ c.actorId }}</span>
                </div>
                <NTag v-if="c.actorId === activeActorId" size="tiny" type="warning" :bordered="false">
                  {{ t('play.combat.activeTag') }}
                </NTag>
                <NTag v-else-if="!isCombatantActive(c)" size="tiny" :bordered="false">
                  {{ t('play.combat.inactiveTag') }}
                </NTag>
              </div>
              <div class="combat-hp-line">
                <Heart :size="12" />
                <div class="combat-hp-bar"><span :style="{ width: hpPercent(c) + '%' }"></span></div>
                <span class="combat-hp-text">{{ c.currentHp ?? 0 }} / {{ c.maxHp ?? 0 }}</span>
              </div>
              <div v-if="c.statusIds?.length" class="combat-statuses">
                <NTag v-for="s in c.statusIds" :key="s" size="tiny" :bordered="false">{{ s }}</NTag>
              </div>
            </div>
          </div>
        </div>
      </div>

      <section class="combat-log-section">
        <h3>{{ t('play.combat.log') }}</h3>
        <div v-if="combat?.log?.length" class="combat-log">
          <div v-for="(entry, idx) in combat.log" :key="idx" class="combat-log-entry" :class="`kind-${combatLogKindKey(entry.kind)}`">
            <span class="combat-log-round">R{{ entry.roundNo }}</span>
            <span class="combat-log-kind">{{ kindLabel(entry.kind) }}</span>
            <span class="combat-log-text">
              <b v-if="logActors(entry)">{{ logActors(entry) }}</b>
              <span v-if="showLogAmount(entry)" class="combat-log-amount">{{ entry.amount }}</span>
              <span v-if="logDescription(entry)" class="combat-log-detail">{{ logDescription(entry) }}</span>
            </span>
          </div>
        </div>
        <div v-else class="hint">{{ t('play.combat.logEmpty') }}</div>
      </section>
    </div>

    <div class="story-bottom combat-bottom">
      <NAlert v-if="error" type="error" :bordered="false" class="mini-alert">{{ t('play.combat.error', { msg: error }) }}</NAlert>
      <div class="combat-action-head">
        <span class="combat-section-title">{{ t('play.combat.legalActions') }}</span>
        <span v-if="selectedAction" class="combat-action-mode">{{ targetModeLabel(selectedAction.targetMode) }}</span>
      </div>

      <div v-if="actionList.length" class="combat-action-list">
        <button
          v-for="action in actionList"
          :key="action.actionId"
          type="button"
          class="combat-action-card"
          :class="{ selected: action.actionId === selectedActionId }"
          :disabled="busy"
          @click="selectAction(action)"
        >
          <span>{{ action.name || action.actionId }}</span>
          <ChevronRight :size="14" />
        </button>
      </div>
      <div v-else class="hint combat-no-actions">{{ t('play.combat.noActions') }}</div>

      <div v-if="selectedAction?.targetMode === 'SINGLE_OPPONENT'" class="combat-target-row">
        <span class="combat-target-label">{{ t('play.combat.target') }}</span>
        <button
          v-for="targetId in selectedAction.legalTargetIds"
          :key="targetId"
          type="button"
          class="target-chip"
          :class="{ selected: targetId === selectedTargetId }"
          :disabled="busy"
          @click="selectTarget(targetId)"
        >
          {{ actorName(targetId) }}
        </button>
      </div>
      <div v-else-if="selectedAction?.targetMode === 'ALL_OPPONENTS'" class="combat-target-row">
        <span class="combat-target-label">{{ t('play.combat.targets') }}</span>
        <NTag v-for="targetId in selectedAction.legalTargetIds" :key="targetId" size="tiny" :bordered="false">
          {{ actorName(targetId) }}
        </NTag>
      </div>

      <NInput
        v-model:value="actionReason"
        size="small"
        maxlength="100"
        :placeholder="t('play.combat.intentPlaceholder')"
        :disabled="busy"
        class="combat-intent-input"
      />

      <div class="combat-action-row">
        <NButton
          type="primary"
          size="large"
          :loading="busy"
          :disabled="!canExecute"
          @click="executeAction"
        >
          <template #icon><Play :size="16" /></template>
          {{ t('play.combat.execute') }}
        </NButton>
        <NButton secondary size="large" :disabled="busy || !actionList.length" @click="emit('ai-action')">
          <template #icon><Sparkles :size="15" /></template>
          {{ t('play.combat.aiAction') }}
        </NButton>
        <NButton secondary size="large" :disabled="busy" @click="toggleJoin">
          <template #icon><UserPlus :size="15" /></template>
          {{ t('play.combat.joinCombat') }}
        </NButton>
        <span class="spacer"></span>
        <NButton
          type="warning"
          secondary
          size="large"
          :loading="busy && canFinish"
          :disabled="busy || !canFinish"
          :title="canFinish ? t('play.combat.finishReady') : t('play.combat.finishHint')"
          @click="emit('finish')"
        >
          <template #icon><Flag :size="15" /></template>
          {{ t('play.combat.finish') }}
        </NButton>
      </div>

      <div v-if="joinOpen" class="combat-join-form">
        <NSelect
          v-model:value="joinActorId"
          size="small"
          filterable
          :options="joinCandidateOptions"
          :placeholder="t('play.combat.joinActorPlaceholder')"
          :disabled="busy || !joinCandidateOptions.length"
          class="combat-join-select"
        />
        <NInput v-model:value="joinSide" size="small" :placeholder="t('play.combat.joinSidePlaceholder')" :disabled="busy" />
        <NButton
          size="small"
          type="primary"
          :disabled="busy || !joinActorId || !String(joinActorId).trim() || !joinSide.trim()"
          @click="submitJoin"
        >
          {{ t('play.combat.joinSubmit') }}
        </NButton>
      </div>
      <div v-if="joinOpen && !joinCandidateOptions.length" class="hint combat-join-hint">{{ t('play.combat.joinNoCandidates') }}</div>
      <div v-else-if="joinOpen" class="hint combat-join-hint">{{ t('play.combat.joinHint') }}</div>
    </div>
  </section>
</template>
