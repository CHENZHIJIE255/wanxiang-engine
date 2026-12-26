import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../../api', () => ({
  api: vi.fn(),
  postJson: vi.fn()
}))

import { api, postJson } from '../../api'
import { usePlayCombat } from './usePlayCombat.js'

const initialState = {
  encounterId: 'enc_1',
  roundNo: 1,
  turnOrder: ['c_hero', 'c_enemy'],
  activeTurnIndex: 0,
  combatants: [
    { actorId: 'c_hero', name: '沈砚', side: 'ally', currentHp: 10, maxHp: 10, statusIds: [] },
    { actorId: 'c_enemy', name: '敌人', side: 'enemy', currentHp: 8, maxHp: 8, statusIds: [] }
  ],
  elapsedMinutes: 0,
  revision: 2,
  log: []
}

const nextState = { ...initialState, revision: 3, activeTurnIndex: 1 }
const legalResponse = {
  active: true,
  actorId: 'c_enemy',
  actions: [{ actionId: 'basic_attack', name: '基础攻击', targetMode: 'SINGLE_OPPONENT', legalTargetIds: ['c_hero'] }]
}

describe('usePlayCombat', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('loads active combat state and legal actions', async () => {
    api.mockImplementation(async (url) => {
      if (url === '/api/combat/state') return { active: true, combat: initialState }
      if (url === '/api/combat/legal-actions') return {
        active: true, actorId: 'c_hero',
        actions: [{ actionId: 'basic_attack', name: '基础攻击', targetMode: 'SINGLE_OPPONENT', legalTargetIds: ['c_enemy'] }]
      }
      return null
    })
    const combat = usePlayCombat()
    await combat.load()
    expect(combat.active.value).toBe(true)
    expect(combat.combat.value.revision).toBe(2)
    expect(combat.actorId.value).toBe('c_hero')
    expect(combat.actions.value.length).toBe(1)
    expect(api).toHaveBeenCalledWith('/api/combat/state')
  })

  it('submits action with revision and refreshes legal actions', async () => {
    let legalActor = 'c_hero'
    api.mockImplementation(async (url) => {
      if (url === '/api/combat/state') return { active: true, combat: initialState }
      if (url === '/api/combat/legal-actions') return {
        active: true,
        actorId: legalActor,
        actions: [{ actionId: 'basic_attack', name: '基础攻击', targetMode: 'SINGLE_OPPONENT', legalTargetIds: ['c_enemy'] }]
      }
      return null
    })
    postJson.mockImplementation(async () => {
      legalActor = 'c_enemy'
      return nextState
    })
    const combat = usePlayCombat()
    await combat.load()
    expect(combat.actorId.value).toBe('c_hero')
    await combat.submitAction('basic_attack', ['c_enemy'], '压制敌人')
    expect(postJson).toHaveBeenCalledWith('/api/combat/action', {
      actorId: 'c_hero', actionId: 'basic_attack', targetIds: ['c_enemy'],
      reason: '压制敌人', expectedRevision: 2
    })
    expect(combat.combat.value.revision).toBe(3)
    expect(combat.actorId.value).toBe('c_enemy')
  })

  it('delegates AI action, join and finish with revision fence', async () => {
    api.mockImplementation(async (url) => {
      if (url === '/api/combat/state') return { active: true, combat: initialState }
      if (url === '/api/combat/legal-actions') return legalResponse
      return null
    })
    postJson.mockResolvedValue(nextState)
    const onFinished = vi.fn()
    const combat = usePlayCombat({ onFinished })
    await combat.load()
    await combat.aiAction()
    expect(postJson).toHaveBeenLastCalledWith('/api/combat/ai-action', { expectedRevision: 2 })
    await combat.joinCombat('c_ally', 'ally')
    expect(postJson).toHaveBeenLastCalledWith('/api/combat/join', {
      actorId: 'c_ally', side: 'ally', expectedRevision: 3
    })
    const outcome = { encounterId: 'enc_1', winningSideId: 'ally' }
    postJson.mockResolvedValue(outcome)
    await combat.finishCombat()
    expect(postJson).toHaveBeenLastCalledWith('/api/combat/finish', { expectedRevision: 3 })
    expect(combat.active.value).toBe(false)
    expect(combat.combat.value).toBeNull()
    expect(onFinished).toHaveBeenCalledWith(outcome)
  })

  it('loads candidates and starts a manual combat proposal', async () => {
    api.mockImplementation(async (url) => {
      if (url === '/api/combat/candidates') return {
        playerId: 'c_hero',
        candidates: [
          { actorId: 'c_hero', name: '沈砚', player: true, onScene: true, inParty: false },
          { actorId: 'c_enemy', name: '敌人', player: false, onScene: true, inParty: false }
        ]
      }
      if (url === '/api/combat/legal-actions') return legalResponse
      return null
    })
    postJson.mockResolvedValue(initialState)
    const combat = usePlayCombat()
    await combat.loadCandidates()
    expect(combat.candidates.value.map(c => c.actorId)).toEqual(['c_hero', 'c_enemy'])
    const proposal = {
      initiatorId: 'c_hero', targetIds: ['c_enemy'],
      initiatorAllyIds: [], targetAllyIds: [], reason: '手动开战'
    }
    const started = await combat.startCombat(proposal)
    expect(postJson).toHaveBeenCalledWith('/api/combat/start', proposal)
    expect(started.revision).toBe(2)
    expect(combat.active.value).toBe(true)
    expect(combat.actorId.value).toBe('c_enemy')
  })

  it('exposes load and action failures without leaking busy state', async () => {
    api.mockRejectedValue(new Error('network down'))
    const combat = usePlayCombat()
    await combat.load()
    expect(combat.active.value).toBe(false)
    expect(combat.error.value).toBe('network down')

    api.mockResolvedValue({ active: true, combat: initialState })
    await combat.load()
    expect(combat.error.value).toBe('')
    postJson.mockRejectedValue(new Error('stale revision'))
    await expect(combat.submitAction('basic_attack', ['c_enemy'])).rejects.toThrow('stale revision')
    expect(combat.busy.value).toBe(false)
    expect(combat.error.value).toBe('stale revision')
  })
})
