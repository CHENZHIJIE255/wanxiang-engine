import { ref, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { useMessage } from 'naive-ui'
import { postJson } from '../api'

/** 游玩页的提议、私下交流与条件确认交互状态。 */
export function usePlaySocial({ busy, privateTargets, refreshState, refreshEvents, refreshFacts }) {
  const { t } = useI18n()
  const message = useMessage()

  const conditionalProposalId = ref('')
  const conditionalText = ref('')
  const privateReplyId = ref('')
  const privateReplyText = ref('')
  const privateComposeOpen = ref(false)
  const privateTarget = ref(null)
  const privateDraft = ref('')
  const proposalComposeOpen = ref(false)
  const proposalTarget = ref(null)
  const proposalTopic = ref('')
  const proposalArgument = ref('')
  const proposalOffer = ref('')
  const proposalGoal = ref('')
  const proposalSteps = ref('')
  const proposalBusy = ref(false)

  const privateTargetOptions = computed(() => (privateTargets.value || [])
    .filter(p => p.name && !['dead', 'captured', 'left'].includes(p.status))
    .map(p => ({ label: p.role ? `${p.name} · ${p.role}` : p.name, value: p.name })))

  function startConditional(p) {
    conditionalProposalId.value = p.id
    conditionalText.value = ''
  }

  function cancelConditional() {
    conditionalProposalId.value = ''
    conditionalText.value = ''
  }

  function startPrivateReply(m) {
    privateReplyId.value = m.id
    privateReplyText.value = ''
  }

  function cancelPrivateReply() {
    privateReplyId.value = ''
    privateReplyText.value = ''
  }

  function startPrivateCompose() {
    proposalComposeOpen.value = false
    privateComposeOpen.value = true
    privateTarget.value = null
    privateDraft.value = ''
  }

  function startProposalCompose() {
    privateComposeOpen.value = false
    proposalComposeOpen.value = true
    proposalTarget.value = null
    proposalTopic.value = ''
    proposalArgument.value = ''
    proposalOffer.value = ''
    proposalGoal.value = ''
    proposalSteps.value = ''
  }

  function cancelProposalCompose() {
    proposalComposeOpen.value = false
    proposalTarget.value = null
    proposalTopic.value = ''
    proposalArgument.value = ''
    proposalOffer.value = ''
    proposalGoal.value = ''
    proposalSteps.value = ''
  }

  async function submitProposal() {
    if (proposalBusy.value) return
    if (!proposalTarget.value) {
      message.warning(t('play.goals.targetRequired'))
      return
    }
    if (!proposalTopic.value.trim() && !proposalGoal.value.trim()) {
      message.warning(t('play.goals.topicRequired'))
      return
    }
    if (!proposalArgument.value.trim()) {
      message.warning(t('play.goals.argumentRequired'))
      return
    }
    proposalBusy.value = true
    try {
      const steps = String(proposalSteps.value || '').split(/[\r\n]+/).map(x => x.trim()).filter(Boolean)
      await postJson('/api/proposals', {
        target: proposalTarget.value,
        topic: proposalTopic.value.trim(),
        argument: proposalArgument.value.trim(),
        offer: proposalOffer.value.trim(),
        suggestedGoal: proposalGoal.value.trim(),
        suggestedSteps: steps,
        evidence: ''
      })
      message.success(t('play.goals.sent'))
      cancelProposalCompose()
      await Promise.allSettled([refreshState(), refreshEvents()])
    } catch (e) {
      message.error(t('play.goals.sendFailed', { msg: e.message }))
    } finally {
      proposalBusy.value = false
    }
  }

  function cancelPrivateCompose() {
    privateComposeOpen.value = false
    privateTarget.value = null
    privateDraft.value = ''
  }

  async function sendPrivateMessage() {
    if (busy.value) return
    if (!privateTarget.value) {
      message.warning(t('play.privateMessages.targetRequired'))
      return
    }
    const text = privateDraft.value.trim()
    if (!text) {
      message.warning(t('play.privateMessages.textRequired'))
      return
    }
    try {
      await postJson('/api/private-messages', { target: privateTarget.value, text })
      message.success(t('play.privateMessages.sent'))
      cancelPrivateCompose()
      await Promise.allSettled([refreshState(), refreshEvents()])
    } catch (e) {
      message.error(t('play.privateMessages.sendFailed', { msg: e.message }))
    }
  }

  async function replyPrivateMessage(m) {
    if (busy.value) return
    const text = privateReplyText.value.trim()
    if (!text) {
      message.warning(t('play.privateMessages.replyRequired'))
      return
    }
    try {
      await postJson(`/api/private-messages/${encodeURIComponent(m.id)}/reply`, { text })
      message.success(t('play.privateMessages.replied'))
      cancelPrivateReply()
      await Promise.allSettled([refreshState(), refreshEvents()])
    } catch (e) {
      message.error(t('play.privateMessages.failed', { msg: e.message }))
    }
  }

  async function decideProposal(p, decision) {
    if (busy.value) return
    let condition = ''
    if (decision === 'conditional') {
      condition = conditionalText.value.trim()
      if (!condition) {
        message.warning(t('play.goals.conditionRequired'))
        return
      }
    }
    try {
      await postJson(`/api/proposals/${encodeURIComponent(p.id)}/decision`, { decision, condition, reason: '' })
      message.success(t('play.goals.decided'))
      cancelConditional()
      await Promise.allSettled([refreshState(), refreshFacts(), refreshEvents()])
    } catch (e) {
      message.error(t('play.goals.failed', { msg: e.message }))
    }
  }

  return {
    conditionalProposalId, conditionalText, privateReplyId, privateReplyText,
    privateComposeOpen, privateTarget, privateDraft,
    proposalComposeOpen, proposalTarget, proposalTopic, proposalArgument, proposalOffer,
    proposalGoal, proposalSteps, proposalBusy, privateTargetOptions,
    startConditional, cancelConditional, startPrivateReply, cancelPrivateReply,
    startPrivateCompose, startProposalCompose, cancelProposalCompose, submitProposal,
    cancelPrivateCompose, sendPrivateMessage, replyPrivateMessage, decideProposal,
  }
}
