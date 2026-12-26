<script setup>
import { computed } from 'vue'
import PlayStoryLog from './PlayStoryLog.vue'
import PlaySocialPanels from './PlaySocialPanels.vue'
import PlayInputBar from './PlayInputBar.vue'

const props = defineProps({
  entries: { type: Array, default: () => [] },
  loadingText: { type: String, default: '' },
  inputText: { type: String, default: '' },
  inputDisabled: { type: Boolean, default: false },
  busy: { type: Boolean, default: false },
  finished: { type: Boolean, default: false },
  options: { type: Array, default: () => [] },
  privateMessageList: { type: Array, default: () => [] },
  outgoingProposalList: { type: Array, default: () => [] },
  pendingProposalList: { type: Array, default: () => [] },
  conditionalProposalId: { type: String, default: '' },
  conditionalText: { type: String, default: '' },
  privateReplyId: { type: String, default: '' },
  privateReplyText: { type: String, default: '' },
  privateComposeOpen: { type: Boolean, default: false },
  privateTarget: { type: [String, Object], default: null },
  privateDraft: { type: String, default: '' },
  proposalComposeOpen: { type: Boolean, default: false },
  proposalTarget: { type: [String, Object], default: null },
  proposalTopic: { type: String, default: '' },
  proposalArgument: { type: String, default: '' },
  proposalOffer: { type: String, default: '' },
  proposalGoal: { type: String, default: '' },
  proposalSteps: { type: String, default: '' },
  proposalBusy: { type: Boolean, default: false },
  privateTargetOptions: { type: Array, default: () => [] }
})

const emit = defineEmits([
  'update:inputText',
  'update:conditionalText', 'update:privateReplyText', 'update:privateTarget', 'update:privateDraft',
  'update:proposalTarget', 'update:proposalTopic', 'update:proposalArgument', 'update:proposalOffer',
  'update:proposalGoal', 'update:proposalSteps',
  'send', 'inputKeydown', 'toggleProposal', 'togglePrivate', 'startCombat',
  'startConditional', 'cancelConditional', 'startPrivateReply', 'cancelPrivateReply', 'replyPrivateMessage',
  'startPrivateCompose', 'cancelPrivateCompose', 'sendPrivateMessage',
  'startProposalCompose', 'cancelProposalCompose', 'submitProposal', 'decideProposal'
])

function model(key) {
  return computed({
    get: () => props[key],
    set: (value) => emit(`update:${key}`, value)
  })
}

const inputTextModel = model('inputText')
const conditionalTextModel = model('conditionalText')
const privateReplyTextModel = model('privateReplyText')
const privateTargetModel = model('privateTarget')
const privateDraftModel = model('privateDraft')
const proposalTargetModel = model('proposalTarget')
const proposalTopicModel = model('proposalTopic')
const proposalArgumentModel = model('proposalArgument')
const proposalOfferModel = model('proposalOffer')
const proposalGoalModel = model('proposalGoal')
const proposalStepsModel = model('proposalSteps')
</script>

<template>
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
        v-model:conditionalText="conditionalTextModel"
        :private-reply-id="privateReplyId"
        v-model:privateReplyText="privateReplyTextModel"
        :private-compose-open="privateComposeOpen"
        v-model:privateTarget="privateTargetModel"
        v-model:privateDraft="privateDraftModel"
        :proposal-compose-open="proposalComposeOpen"
        v-model:proposalTarget="proposalTargetModel"
        v-model:proposalTopic="proposalTopicModel"
        v-model:proposalArgument="proposalArgumentModel"
        v-model:proposalOffer="proposalOfferModel"
        v-model:proposalGoal="proposalGoalModel"
        v-model:proposalSteps="proposalStepsModel"
        :proposal-busy="proposalBusy"
        :private-target-options="privateTargetOptions"
        @startConditional="emit('startConditional', $event)"
        @cancelConditional="emit('cancelConditional')"
        @startPrivateReply="emit('startPrivateReply', $event)"
        @cancelPrivateReply="emit('cancelPrivateReply')"
        @replyPrivateMessage="emit('replyPrivateMessage', $event)"
        @startPrivateCompose="emit('startPrivateCompose')"
        @cancelPrivateCompose="emit('cancelPrivateCompose')"
        @sendPrivateMessage="emit('sendPrivateMessage')"
        @startProposalCompose="emit('startProposalCompose')"
        @cancelProposalCompose="emit('cancelProposalCompose')"
        @submitProposal="emit('submitProposal')"
        @decideProposal="(p, decision) => emit('decideProposal', p, decision)"
      />

      <PlayInputBar
        v-model:inputText="inputTextModel"
        :input-disabled="inputDisabled"
        :busy="busy"
        :finished="finished"
        :options="options"
        :private-target-options="privateTargetOptions"
        :proposal-busy="proposalBusy"
        :proposal-compose-open="proposalComposeOpen"
        :private-compose-open="privateComposeOpen"
        @send="emit('send', $event)"
        @inputKeydown="emit('inputKeydown', $event)"
        @toggleProposal="emit('toggleProposal')"
        @togglePrivate="emit('togglePrivate')"
        @startCombat="emit('startCombat')"
      />
    </div>
  </section>
</template>
