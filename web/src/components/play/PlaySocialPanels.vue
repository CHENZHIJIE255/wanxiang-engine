<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { NButton, NInput, NSelect } from 'naive-ui'

const props = defineProps({
  privateMessageList: { type: Array, default: () => [] },
  outgoingProposalList: { type: Array, default: () => [] },
  pendingProposalList: { type: Array, default: () => [] },
  busy: { type: Boolean, default: false },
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
  'update:conditionalText', 'update:privateReplyText', 'update:privateTarget', 'update:privateDraft',
  'update:proposalTarget', 'update:proposalTopic', 'update:proposalArgument', 'update:proposalOffer',
  'update:proposalGoal', 'update:proposalSteps',
  'startConditional', 'cancelConditional', 'startPrivateReply', 'cancelPrivateReply', 'replyPrivateMessage',
  'startPrivateCompose', 'cancelPrivateCompose', 'sendPrivateMessage',
  'startProposalCompose', 'cancelProposalCompose', 'submitProposal', 'decideProposal'
])
const { t } = useI18n()

function model(key) {
  return computed({
    get: () => props[key],
    set: (value) => emit(`update:${key}`, value)
  })
}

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
  <div class="play-social-panels">
            <div v-if="privateMessageList.length" class="goal-proposals private-messages">
              <div class="goal-proposals-title">{{ t('play.privateMessages.title') }}</div>
              <div v-for="m in privateMessageList" :key="m.id" class="goal-proposal private-message">
                <div class="goal-proposal-head"><b>{{ t('play.privateMessages.from') }} {{ m.fromName }}</b></div>
                <div class="goal-proposal-text">{{ m.text }}</div>
                <template v-if="privateReplyId === m.id">
                  <NInput
                    v-model:value="privateReplyTextModel"
                    size="small"
                    type="textarea"
                    :autosize="{ minRows: 1, maxRows: 3 }"
                    :placeholder="t('play.privateMessages.replyPlaceholder')"
                    :disabled="busy"
                  />
                  <div class="goal-proposal-actions">
                    <NButton size="tiny" type="primary" :disabled="busy" @click="emit('replyPrivateMessage', m)">{{ t('play.privateMessages.reply') }}</NButton>
                    <NButton size="tiny" secondary :disabled="busy" @click="emit('cancelPrivateReply')">{{ t('play.goals.cancel') }}</NButton>
                  </div>
                </template>
                <div v-else class="goal-proposal-actions">
                  <NButton size="tiny" secondary :disabled="busy" @click="emit('startPrivateReply', m)">{{ t('play.privateMessages.reply') }}</NButton>
                </div>
              </div>
            </div>
            <div v-if="outgoingProposalList.length" class="goal-proposals outgoing-proposals">
              <div class="goal-proposals-title">{{ t('play.goals.outgoingTitle') }}</div>
              <div v-for="op in outgoingProposalList" :key="op.id" class="goal-proposal">
                <div class="goal-proposal-head"><b>{{ t('play.goals.youTo') }} {{ op.to }}：{{ op.topic }}</b></div>
                <div v-if="op.suggestedGoal" class="goal-proposal-meta">{{ t('play.goals.suggestedGoal') }}：{{ op.suggestedGoal }}</div>
                <div class="goal-proposal-meta">{{ t('play.goals.waitingAI') }}</div>
              </div>
            </div>
            <div v-if="pendingProposalList.length" class="goal-proposals">
              <div class="goal-proposals-title">{{ t('play.goals.pendingTitle') }}</div>
              <div class="goal-proposals-hint">{{ t('play.goals.responseHint') }}</div>
              <div v-for="p in pendingProposalList" :key="p.id" class="goal-proposal">
                <div class="goal-proposal-head">
                  <b>{{ t('play.goals.from') }} {{ p.from }}：{{ p.topic }}</b>
                </div>
                <div v-if="p.argument" class="goal-proposal-text">{{ p.argument }}</div>
                <div v-if="p.offer" class="goal-proposal-meta">{{ t('play.goals.offer') }}：{{ p.offer }}</div>
                <div v-if="p.suggestedGoal" class="goal-proposal-meta">{{ t('play.goals.suggestedGoal') }}：{{ p.suggestedGoal }}</div>
                <ul v-if="p.suggestedSteps?.length" class="goal-steps">
                  <li v-for="(st, i) in p.suggestedSteps" :key="i">{{ st }}</li>
                </ul>
                <template v-if="conditionalProposalId === p.id">
                  <NInput
                    v-model:value="conditionalTextModel"
                    size="small"
                    :placeholder="t('play.goals.conditionPlaceholder')"
                    :disabled="busy"
                  />
                  <div class="goal-proposal-actions">
                    <NButton size="tiny" type="primary" :disabled="busy" @click="emit('decideProposal', p, 'conditional')">{{ t('play.goals.confirmConditional') }}</NButton>
                    <NButton size="tiny" secondary :disabled="busy" @click="emit('cancelConditional')">{{ t('play.goals.cancel') }}</NButton>
                  </div>
                </template>
                <div v-else class="goal-proposal-actions">
                  <NButton size="tiny" type="primary" :disabled="busy" @click="emit('decideProposal', p, 'accepted')">{{ t('play.goals.accept') }}</NButton>
                  <NButton size="tiny" secondary :disabled="busy" @click="emit('startConditional', p)">{{ t('play.goals.conditional') }}</NButton>
                  <NButton size="tiny" secondary :disabled="busy" @click="emit('decideProposal', p, 'rejected')">{{ t('play.goals.reject') }}</NButton>
                </div>
              </div>
            </div>
            <div v-if="proposalComposeOpen && privateTargetOptions.length" class="private-composer proposal-composer">
              <div class="private-composer-head">
                <span class="private-composer-title">{{ t('play.goals.composeTitle') }}</span>
                <span class="private-composer-hint">{{ t('play.goals.composeHint') }}</span>
              </div>
              <div class="proposal-help">
                <div>{{ t('play.goals.composeHelp') }}</div>
                <div class="proposal-example">{{ t('play.goals.composeExample') }}</div>
              </div>
              <div class="proposal-composer-fields">
                <label>
                  <span>{{ t('play.goals.fieldTarget') }}</span>
                  <NSelect
                    v-model:value="proposalTargetModel"
                    size="small"
                    :options="privateTargetOptions"
                    :placeholder="t('play.goals.targetPlaceholder')"
                    :disabled="busy || proposalBusy"
                  />
                </label>
                <label>
                  <span>{{ t('play.goals.fieldTopic') }}</span>
                  <NInput v-model:value="proposalTopicModel" size="small" :maxlength="80" :placeholder="t('play.goals.topic')" :disabled="busy || proposalBusy" />
                </label>
                <label class="span2">
                  <span>{{ t('play.goals.fieldGoal') }}</span>
                  <NInput v-model:value="proposalGoalModel" size="small" :maxlength="160" :placeholder="t('play.goals.suggestedGoalOptional')" :disabled="busy || proposalBusy" />
                </label>
                <label class="span2">
                  <span>{{ t('play.goals.fieldOffer') }}</span>
                  <NInput v-model:value="proposalOfferModel" size="small" :maxlength="200" :placeholder="t('play.goals.offerOptional')" :disabled="busy || proposalBusy" />
                </label>
                <label class="span2">
                  <span>{{ t('play.goals.fieldArgument') }}</span>
                  <NInput
                    v-model:value="proposalArgumentModel"
                    type="textarea"
                    size="small"
                    :maxlength="300"
                    :autosize="{ minRows: 2, maxRows: 4 }"
                    :placeholder="t('play.goals.argument')"
                    :disabled="busy || proposalBusy"
                  />
                </label>
                <label class="span2">
                  <span>{{ t('play.goals.fieldSteps') }}</span>
                  <NInput
                    v-model:value="proposalStepsModel"
                    type="textarea"
                    size="small"
                    :autosize="{ minRows: 2, maxRows: 4 }"
                    :placeholder="t('play.goals.suggestedSteps')"
                    :disabled="busy || proposalBusy"
                  />
                </label>
              </div>
              <div class="private-composer-actions">
                <NButton size="tiny" type="primary" :loading="proposalBusy" :disabled="busy" @click="emit('submitProposal')">{{ t('play.goals.sendProposal') }}</NButton>
                <NButton size="tiny" secondary :disabled="proposalBusy" @click="emit('cancelProposalCompose')">{{ t('common.cancel') }}</NButton>
              </div>
            </div>
            <div v-if="privateComposeOpen && privateTargetOptions.length" class="private-composer">
              <div class="private-composer-head">
                <span class="private-composer-title">{{ t('play.privateMessages.composeTitle') }}</span>
                <span class="private-composer-hint">{{ t('play.privateMessages.composeHint') }}</span>
              </div>
              <div class="private-composer-fields">
                <NSelect
                  v-model:value="privateTargetModel"
                  size="small"
                  :options="privateTargetOptions"
                  :placeholder="t('play.privateMessages.targetPlaceholder')"
                  :disabled="busy"
                />
                <NInput
                  v-model:value="privateDraftModel"
                  size="small"
                  type="textarea"
                  :autosize="{ minRows: 1, maxRows: 3 }"
                  :placeholder="t('play.privateMessages.textPlaceholder')"
                  :disabled="busy"
                />
              </div>
              <div class="private-composer-actions">
                <NButton size="tiny" type="primary" :disabled="busy" @click="emit('sendPrivateMessage')">{{ t('play.privateMessages.send') }}</NButton>
                <NButton size="tiny" secondary :disabled="busy" @click="emit('cancelPrivateCompose')">{{ t('common.cancel') }}</NButton>
              </div>
            </div>
  </div>
</template>
