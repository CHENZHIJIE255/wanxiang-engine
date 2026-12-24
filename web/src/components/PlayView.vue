<script setup>
import { useI18n } from 'vue-i18n'
import { useMessage, useDialog } from 'naive-ui'
import PlayerCardModal from './PlayerCardModal.vue'
import PlaySidePanel from './PlaySidePanel.vue'
import RollbackModal from './RollbackModal.vue'
import SaveSlotsModal from './SaveSlotsModal.vue'
import PlayTopbar from './play/PlayTopbar.vue'
import PlayStoryLog from './play/PlayStoryLog.vue'
import PlaySocialPanels from './play/PlaySocialPanels.vue'
import PlayInputBar from './play/PlayInputBar.vue'
import { usePlayData } from '../composables/play/usePlayData'
import { usePlaySession } from '../composables/play/usePlaySession'
import { usePlaySocial } from '../composables/usePlaySocial'

const emit = defineEmits(['portal'])
const { t, locale } = useI18n()
const message = useMessage()
const dialog = useDialog()

const data = usePlayData({ t, locale })
const session = usePlaySession({ data, t, message, dialog })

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

function toggleProposalCompose() {
  if (proposalComposeOpen.value) cancelProposalCompose()
  else startProposalCompose()
}

function togglePrivateCompose() {
  if (privateComposeOpen.value) cancelPrivateCompose()
  else startPrivateCompose()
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
      :busy="busy"
      @portal="emit('portal')"
      @exit-preview="exitPreview"
      @open-save="openSaveModal"
      @open-player-card="openPlayerCard"
      @confirm-reset="confirmReset"
    />

    <main class="play-main">
      <section class="story-panel">
        <PlayStoryLog :entries="entries" :loading-text="loadingText" />

        <div class="story-bottom">
          <div v-if="loadingText" class="loading-line">
            <span class="pulse-dot"></span>{{ loadingText }}
          </div>

          <PlaySocialPanels
            :private-message-list="privateMessageList"
            :outgoing-proposal-list="outgoingProposalList"
            :pending-proposal-list="pendingProposalList"
            :busy="busy"
            :conditional-proposal-id="conditionalProposalId"
            v-model:conditionalText="conditionalText"
            :private-reply-id="privateReplyId"
            v-model:privateReplyText="privateReplyText"
            :private-compose-open="privateComposeOpen"
            v-model:privateTarget="privateTarget"
            v-model:privateDraft="privateDraft"
            :proposal-compose-open="proposalComposeOpen"
            v-model:proposalTarget="proposalTarget"
            v-model:proposalTopic="proposalTopic"
            v-model:proposalArgument="proposalArgument"
            v-model:proposalOffer="proposalOffer"
            v-model:proposalGoal="proposalGoal"
            v-model:proposalSteps="proposalSteps"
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
          />

          <PlayInputBar
            v-model:inputText="inputText"
            :input-disabled="inputDisabled"
            :busy="busy"
            :finished="finished"
            :options="options"
            :private-target-options="privateTargetOptions"
            :proposal-busy="proposalBusy"
            :proposal-compose-open="proposalComposeOpen"
            :private-compose-open="privateComposeOpen"
            @send="send"
            @inputKeydown="onInputKeydown"
            @toggleProposal="toggleProposalCompose"
            @togglePrivate="togglePrivateCompose"
          />
        </div>
      </section>

      <PlaySidePanel
        :side-tab="sideTab"
        :rollback-info-text="rollbackInfoText"
        :available-steps="availableSteps"
        :busy="busy"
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
    <SaveSlotsModal v-model:show="saveModal" @loaded="onSaveLoaded" />
    <RollbackModal
      v-model:show="rollbackModal"
      :current-turn="Number(snapshots.currentTurn || 0)"
      :available="availableSteps"
      @confirmed="onRolledBack"
    />
  </div>
</template>
