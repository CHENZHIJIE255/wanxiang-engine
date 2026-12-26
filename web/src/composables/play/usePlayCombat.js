import { computed, ref } from 'vue'
import { api, postJson } from '../../api'

/**
 * 战斗循环状态与 API 封装：
 * - 只依赖 api/postJson，不依赖 Story 的 session/data/social composable；
 * - 所有提交都带当前 revision，成功后用服务端返回的 CombatState 覆盖本地状态；
 * - 结束战斗时返回 CombatOutcome 并回调 onFinished，由页面层刷新 Story 数据。
 */
export function usePlayCombat({ onFinished } = {}) {
  const active = ref(false)
  const combat = ref(null)
  const legal = ref(null)
  const candidates = ref([])
  const busy = ref(false)
  const error = ref('')
  const lastOutcome = ref(null)

  const actorId = computed(() => {
    const fromLegal = legal.value?.actorId
    if (fromLegal) return fromLegal
    if (!combat.value) return ''
    const order = Array.isArray(combat.value.turnOrder) ? combat.value.turnOrder : []
    const index = Number(combat.value.activeTurnIndex ?? 0)
    return order[index] || ''
  })

  const actions = computed(() => (Array.isArray(legal.value?.actions) ? legal.value.actions : []))

  async function load() {
    error.value = ''
    try {
      const state = await api('/api/combat/state')
      if (state?.active && state.combat) {
        active.value = true
        combat.value = state.combat
        await Promise.all([refreshLegal(), loadCandidates()])
      } else {
        active.value = false
        combat.value = null
        legal.value = null
      }
      return state
    } catch (e) {
      active.value = false
      combat.value = null
      legal.value = null
      error.value = e.message
      return null
    }
  }

  async function refreshLegal() {
    try {
      const data = await api('/api/combat/legal-actions')
      legal.value = data?.active ? data : { actorId: '', actions: [] }
    } catch (e) {
      legal.value = { actorId: '', actions: [] }
      error.value = e.message
    }
    return legal.value
  }

  async function loadCandidates() {
    error.value = ''
    try {
      const data = await api('/api/combat/candidates')
      candidates.value = Array.isArray(data?.candidates) ? data.candidates : []
      return data
    } catch (e) {
      candidates.value = []
      error.value = e.message
      return null
    }
  }

  async function startCombat(proposal) {
    if (busy.value) return null
    busy.value = true
    error.value = ''
    try {
      const next = await postJson('/api/combat/start', proposal)
      lastOutcome.value = null
      combat.value = next
      active.value = true
      await Promise.all([refreshLegal(), loadCandidates()])
      return next
    } catch (e) {
      error.value = e.message
      throw e
    } finally {
      busy.value = false
    }
  }

  async function submitAction(actionId, targetIds = [], reason = '') {
    if (!combat.value) throw new Error('No active combat')
    const body = {
      actorId: actorId.value,
      actionId,
      targetIds: Array.isArray(targetIds) ? targetIds : [],
      reason: reason || '',
      expectedRevision: combat.value.revision
    }
    return commitState('/api/combat/action', body)
  }

  async function aiAction() {
    if (!combat.value) throw new Error('No active combat')
    return commitState('/api/combat/ai-action', { expectedRevision: combat.value.revision })
  }

  async function joinCombat(joinActorId, side) {
    if (!combat.value) throw new Error('No active combat')
    return commitState('/api/combat/join', {
      actorId: joinActorId,
      side,
      expectedRevision: combat.value.revision
    })
  }

  async function finishCombat() {
    if (!combat.value) throw new Error('No active combat')
    if (busy.value) return null
    busy.value = true
    error.value = ''
    try {
      const outcome = await postJson('/api/combat/finish', { expectedRevision: combat.value.revision })
      lastOutcome.value = outcome
      active.value = false
      combat.value = null
      legal.value = null
      if (onFinished) await onFinished(outcome)
      return outcome
    } catch (e) {
      error.value = e.message
      throw e
    } finally {
      busy.value = false
    }
  }

  async function commitState(url, body) {
    if (busy.value) return null
    busy.value = true
    error.value = ''
    try {
      const next = await postJson(url, body)
      combat.value = next
      active.value = true
      await refreshLegal()
      return next
    } catch (e) {
      error.value = e.message
      throw e
    } finally {
      busy.value = false
    }
  }

  return {
    active, combat, legal, candidates, busy, error, lastOutcome, actorId, actions,
    load, refreshLegal, loadCandidates, startCombat, submitAction, aiAction, joinCombat, finishCombat
  }
}
