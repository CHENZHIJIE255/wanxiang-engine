<script setup>
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useMessage, useDialog } from 'naive-ui'
import PlayerCardModal from './PlayerCardModal.vue'
import PlaySidePanel from './PlaySidePanel.vue'
import RollbackModal from './RollbackModal.vue'
import SaveSlotsModal from './SaveSlotsModal.vue'
import PlayTopbar from './play/PlayTopbar.vue'
import PlayStoryPanel from './play/PlayStoryPanel.vue'
import PlayCombatPanel from './play/PlayCombatPanel.vue'
import PlayCombatStartModal from './play/PlayCombatStartModal.vue'
import { usePlayData } from '../composables/play/usePlayData'
import { usePlaySession } from '../composables/play/usePlaySession'
import { usePlaySocial } from '../composables/usePlaySocial'
import { usePlayCombat } from '../composables/play/usePlayCombat'
import { isCombatEnded } from '../utils/combatHelpers'

const emit = defineEmits(['portal'])
const { t, locale } = useI18n()
const message = useMessage()
const dialog = useDialog()

const data = usePlayData({ t, locale })
const combat = usePlayCombat({ onFinished: handleCombatFinished })
const session = usePlaySession({
  data, t, message, dialog,
  onReset: () => combat.load(),
  onTurnSettled: () => combat.load()
})

const {
  meta, state, snapshots, clockText, availableSteps, rollbackInfoText, locationText, locationPath,
  endingTextValue, inventory, npcList, sideQuestList, playerGoalList, facts, factsError, codex,
  codexError, peopleList, memories, memoriesError, impressionsError, impressionsList, events,
  llmLabel, privateTargets, pendingProposalList, outgoingProposalList, privateMessageList
} = data

const {
  entries, options, inputText, busy, loadingText, finished, inputDisabled, sideTab, playerModal,
  rollbackModal, saveModal, previewInfo, send, onInputKeydown, openPlayerCard, onPlayerCardSaved,
  confirmReset, openRollback, onRolledBack, openSaveModal, onSaveLoaded, exitPreview
} = session

const {
  conditionalProposalId, conditionalText, privateReplyId, privateReplyText,
  privateComposeOpen, privateTarget, privateDraft,
  proposalComposeOpen, proposalTarget, proposalTopic, proposalArgument, proposalOffer,
  proposalGoal, proposalSteps, proposalBusy, privateTargetOptions,
  startConditional, cancelConditional, startPrivateReply, cancelPrivateReply,
  startPrivateCompose, startProposalCompose, cancelProposalCompose, submitProposal,
  cancelPrivateCompose, sendPrivateMessage, replyPrivateMessage, decideProposal,
} = usePlaySocial({
  busy,
  privateTargets,
  refreshState: data.refreshState,
  refreshEvents: data.refreshEvents,
  refreshFacts: data.refreshFacts
})

const {
  active: combatActive, combat: combatState, legal: combatLegal,
  candidates: combatCandidates, busy: combatBusy, error: combatError, load: loadCombat,
  loadCandidates: loadCombatCandidates, startCombat: startCombatAction,
  submitAction: submitCombatAction, aiAction: combatAiAction,
  joinCombat: combatJoinCombat, finishCombat: combatFinishCombat
} = combat

const shellBusy = computed(() => busy.value || combatBusy.value)
const combatCanFinish = computed(() => !!combatState.value && isCombatEnded(combatState.value))
const combatStartOpen = ref(false)

onMounted(() => {
  combat.load()
})

function toggleProposalCompose() {
  if (proposalComposeOpen.value) cancelProposalCompose()
  else startProposalCompose()
}

function togglePrivateCompose() {
  if (privateComposeOpen.value) cancelPrivateCompose()
  else startPrivateCompose()
}

async function openCombatStart() {
  if (shellBusy.value) return
  combatStartOpen.value = true
  const data = await loadCombatCandidates()
  if (!data) message.error(t('play.combat.loadCandidatesFailed', { msg: combatError.value || 'error' }))
}

async function handleCombatStart(proposal) {
  try {
    await startCombatAction(proposal)
    combatStartOpen.value = false
    message.success(t('play.combat.started'))
  } catch (e) {
    message.error(t('play.combat.startFailed', { msg: e.message }))
  }
}

async function handleCombatAction({ actionId, targetIds, reason }) {
  try {
    await submitCombatAction(actionId, targetIds, reason)
  } catch (e) {
    message.error(t('play.combat.actionFailed', { msg: e.message }))
  }
}

async function handleCombatAiAction() {
  try {
    await combatAiAction()
  } catch (e) {
    message.error(t('play.combat.actionFailed', { msg: e.message }))
  }
}

async function handleCombatJoin({ actorId, side }) {
  try {
    await combatJoinCombat(actorId, side)
    message.success(t('play.combat.joinSuccess'))
  } catch (e) {
    message.error(t('play.combat.actionFailed', { msg: e.message }))
  }
}

async function handleCombatFinish() {
  try {
    await combatFinishCombat()
  } catch (e) {
    message.error(t('play.combat.actionFailed', { msg: e.message }))
  }
}

async function handleCombatFinished(outcome) {
  await session.initPlay()
  const winner = outcome?.winningSideId || t('play.combat.draw')
  message.success(t('play.combat.finishedMessage', { winner }))
}

async function handleRolledBack(payload) {
  await onRolledBack(payload)
  await loadCombat()
}

async function handleSaveLoaded(payload) {
  await onSaveLoaded(payload)
  await loadCombat()
}
</script>

<template>
  <div class="play-screen">
    <PlayTopbar
      :meta="meta"
      :clock-text="clockText"
      :turn-no="state?.data?.turnNo ?? 0"
      :preview-info="previewInfo"
      :llm-label="llmLabel"
      :busy="shellBusy"
      :in-combat="combatActive"
      @portal="emit('portal')"
      @exit-preview="exitPreview"
      @open-save="openSaveModal"
      @open-player-card="openPlayerCard"
      @confirm-reset="confirmReset"
    />

    <main class="play-main">
      <PlayStoryPanel
        v-if="!combatActive"
        :entries="entries"
        :loading-text="loadingText"
        v-model:inputText="inputText"
        :input-disabled="inputDisabled"
        :busy="busy"
        :finished="finished"
        :options="options"
        v-model:conditionalText="conditionalText"
        v-model:privateReplyText="privateReplyText"
        v-model:privateTarget="privateTarget"
        v-model:privateDraft="privateDraft"
        v-model:proposalTarget="proposalTarget"
        v-model:proposalTopic="proposalTopic"
        v-model:proposalArgument="proposalArgument"
        v-model:proposalOffer="proposalOffer"
        v-model:proposalGoal="proposalGoal"
        v-model:proposalSteps="proposalSteps"
        :private-message-list="privateMessageList"
        :outgoing-proposal-list="outgoingProposalList"
        :pending-proposal-list="pendingProposalList"
        :conditional-proposal-id="conditionalProposalId"
        :private-reply-id="privateReplyId"
        :private-compose-open="privateComposeOpen"
        :proposal-compose-open="proposalComposeOpen"
        :proposal-busy="proposalBusy"
        :private-target-options="privateTargetOptions"
        @startConditional="startConditional"
        @cancelConditional="cancelConditional"
        @startPrivateReply="startPrivateReply"
        @cancelPrivateReply="cancelPrivateReply"
        @replyPrivateMessage="replyPrivateMessage"
        @startPrivateCompose="startPrivateCompose"
        @cancelPrivateCompose="cancelPrivateCompose"
        @sendPrivateMessage="sendPrivateMessage"
        @startProposalCompose="startProposalCompose"
        @cancelProposalCompose="cancelProposalCompose"
        @submitProposal="submitProposal"
        @decideProposal="decideProposal"
        @send="send"
        @inputKeydown="onInputKeydown"
        @toggleProposal="toggleProposalCompose"
        @togglePrivate="togglePrivateCompose"
        @startCombat="openCombatStart"
      />

      <PlayCombatPanel
        v-else
        :combat="combatState"
        :legal="combatLegal"
        :candidates="combatCandidates"
        :busy="combatBusy"
        :error="combatError"
        :can-finish="combatCanFinish"
        @action="handleCombatAction"
        @ai-action="handleCombatAiAction"
        @join="handleCombatJoin"
        @finish="handleCombatFinish"
      />

      <PlaySidePanel
        :side-tab="sideTab"
        :rollback-info-text="rollbackInfoText"
        :available-steps="availableSteps"
        :busy="shellBusy"
        :clock-text="clockText"
        :location-text="locationText"
        :location-path="locationPath"
        :state="state"
        :meta="meta"
        :ending-text-value="endingTextValue"
        :inventory="inventory"
        :npc-list="npcList"
        :player-goal-list="playerGoalList"
        :facts-error="factsError"
        :codex-error="codexError"
        :codex="codex"
        :side-quest-list="sideQuestList"
        :facts="facts"
        :people-list="peopleList"
        :memories-error="memoriesError"
        :memories="memories"
        :impressions-error="impressionsError"
        :impressions-list="impressionsList"
        :events="events"
        @update:side-tab="sideTab = $event"
        @rollback="openRollback"
      />
    </main>

    <PlayerCardModal v-model:show="playerModal" @saved="onPlayerCardSaved" />
    <SaveSlotsModal v-model:show="saveModal" @loaded="handleSaveLoaded" />
    <PlayCombatStartModal
      v-model:show="combatStartOpen"
      :candidates="combatCandidates"
      :busy="combatBusy || busy"
      @start="handleCombatStart"
    />
    <RollbackModal
      v-model:show="rollbackModal"
      :current-turn="Number(snapshots.currentTurn || 0)"
      :available="availableSteps"
      @confirmed="handleRolledBack"
    />
  </div>
</template>
