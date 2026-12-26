/** 战斗面板纯工具：活跃判定、阵营分组、当前行动者与日志显示。 */

export const COMBAT_TERMINAL_STATUSES = new Set([
  'dead', 'unconscious', 'incapacitated', 'defeated', 'fled', 'captured', 'surrendered'
])

export function isCombatantActive(combatant) {
  if (!combatant) return false
  if (Number(combatant.currentHp ?? 0) <= 0) return false
  const statuses = Array.isArray(combatant.statusIds) ? combatant.statusIds : []
  return !statuses.some(status => COMBAT_TERMINAL_STATUSES.has(status))
}

export function activeCombatSideIds(combat) {
  const sides = []
  const combatants = Array.isArray(combat?.combatants) ? combat.combatants : []
  for (const c of combatants) {
    if (isCombatantActive(c) && c.side && !sides.includes(c.side)) sides.push(c.side)
  }
  return sides
}

export function isCombatEnded(combat) {
  if (!combat) return true
  return activeCombatSideIds(combat).length <= 1
}

export function activeCombatantId(combat) {
  if (!combat) return ''
  const order = Array.isArray(combat.turnOrder) ? combat.turnOrder : []
  const index = Number(combat.activeTurnIndex ?? 0)
  if (!order.length || index < 0 || index >= order.length) return ''
  return order[index]
}

export function groupCombatantsBySide(combat) {
  const groups = []
  const bySide = new Map()
  const combatants = Array.isArray(combat?.combatants) ? combat.combatants : []
  for (const combatant of combatants) {
    if (!combatant) continue
    const side = combatant.side || ''
    let group = bySide.get(side)
    if (!group) {
      group = { side, combatants: [] }
      bySide.set(side, group)
      groups.push(group)
    }
    group.combatants.push(combatant)
  }
  return groups
}

export function combatantName(combat, actorId) {
  if (!actorId) return ''
  const combatants = Array.isArray(combat?.combatants) ? combat.combatants : []
  const found = combatants.find(c => c && c.actorId === actorId)
  return found?.name || actorId
}

export function combatLogKindKey(kind) {
  return String(kind || '').trim().toLowerCase()
}
