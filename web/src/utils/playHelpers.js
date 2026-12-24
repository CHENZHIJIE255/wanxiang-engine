/** 游玩页纯工具：时钟、地区链与日志条目标签。 */

export function formatClock(clock, locale) {
  if (!clock) return ''
  const hh = String(clock.hour ?? 0).padStart(2, '0')
  const mm = String(clock.minute ?? 0).padStart(2, '0')
  return locale === 'en'
    ? `Day ${clock.day ?? 1} · ${hh}:${mm}`
    : `第${clock.day ?? 1}天 ${hh}:${mm}`
}

export function formatTime(h, locale) {
  if (!h) return ''
  return formatClock({ day: h.day, hour: h.hour, minute: h.minute }, locale)
}

export function buildLocationPath(state, meta) {
  if (!state) return []
  const names = meta?.locations || {}
  const parents = meta?.regionParents || {}
  const chain = []
  const seen = new Set()
  let id = state.location || ''
  while (id && names[id] && !seen.has(id) && chain.length < 32) {
    seen.add(id)
    chain.unshift(names[id])
    id = parents[id] || ''
  }
  if (!chain.length) {
    const label = (state.data && state.data.location) || names[state.location] || state.location || ''
    return label && label !== '—' ? [label] : []
  }
  return chain
}

export function entryLabel(entry, t, locale) {
  if (!entry) return ''
  switch (entry.role) {
    case 'player':
      return entry.turnNo != null ? t('play.playerTurn', { turn: entry.turnNo }) : t('play.you')
    case 'gm':
      if (entry.current) return t('play.currentScene', { turn: entry.turn })
      return entry.clock ? t('play.gmTime', { time: formatClock(entry.clock, locale) }) : t('play.gm')
    case 'scene': return t('play.scene')
    case 'system': return t('play.system')
    case 'error': return t('play.error')
    case 'hint': return t('play.hint')
    default: return ''
  }
}
