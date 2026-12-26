import { describe, expect, it } from 'vitest'
import {
  activeCombatantId,
  activeCombatSideIds,
  combatantName,
  combatLogKindKey,
  groupCombatantsBySide,
  isCombatEnded,
  isCombatantActive
} from './combatHelpers.js'

const combat = {
  encounterId: 'enc_1',
  roundNo: 2,
  turnOrder: ['c_hero', 'c_enemy'],
  activeTurnIndex: 1,
  combatants: [
    { actorId: 'c_hero', name: '沈砚', side: 'ally', currentHp: 6, maxHp: 10, statusIds: [] },
    { actorId: 'c_enemy', name: '敌人', side: 'enemy', currentHp: 0, maxHp: 8, statusIds: [] },
    { actorId: 'c_third', name: '第三者', side: 'third', currentHp: 3, maxHp: 8, statusIds: ['fled'] }
  ]
}

describe('combatHelpers', () => {
  it('checks active combatants and active sides', () => {
    expect(isCombatantActive(combat.combatants[0])).toBe(true)
    expect(isCombatantActive(combat.combatants[1])).toBe(false)
    expect(isCombatantActive(combat.combatants[2])).toBe(false)
    expect(activeCombatSideIds(combat)).toEqual(['ally'])
    expect(isCombatEnded(combat)).toBe(true)
    expect(isCombatEnded({ ...combat, combatants: [
      combat.combatants[0],
      { ...combat.combatants[1], currentHp: 4 }
    ] })).toBe(false)
  })

  it('groups combatants by side and resolves active actor', () => {
    expect(groupCombatantsBySide(combat).map(g => g.side)).toEqual(['ally', 'enemy', 'third'])
    expect(activeCombatantId(combat)).toBe('c_enemy')
    expect(combatantName(combat, 'c_hero')).toBe('沈砚')
    expect(combatantName(combat, 'missing')).toBe('missing')
    expect(combatLogKindKey('STATUS_ADD')).toBe('status_add')
  })
})
