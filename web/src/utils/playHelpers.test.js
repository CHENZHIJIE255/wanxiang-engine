import { describe, expect, it } from 'vitest'
import { buildLocationPath, entryLabel, formatClock } from './playHelpers.js'

const t = (key, params = {}) => `${key}${params.turn != null ? ':' + params.turn : ''}${params.time ? ':' + params.time : ''}`

describe('playHelpers', () => {
  it('formats clock by locale', () => {
    expect(formatClock({ day: 2, hour: 7, minute: 5 }, 'zh')).toBe('第2天 07:05')
    expect(formatClock({ day: 2, hour: 7, minute: 5 }, 'en')).toBe('Day 2 · 07:05')
    expect(formatClock(null, 'zh')).toBe('')
  })

  it('builds region hierarchy path and falls back to location label', () => {
    const meta = {
      locations: { r_root: 'Root', r_sub: 'Sub', r_leaf: 'Leaf' },
      regionParents: { r_leaf: 'r_sub', r_sub: 'r_root' }
    }
    expect(buildLocationPath({ location: 'r_leaf', data: {} }, meta)).toEqual(['Root', 'Sub', 'Leaf'])
    expect(buildLocationPath({ location: 'unknown', data: { location: 'Plain Room' } }, meta)).toEqual(['Plain Room'])
    expect(buildLocationPath(null, meta)).toEqual([])
  })

  it('labels entries by role and turn', () => {
    expect(entryLabel({ role: 'player', turnNo: 2 }, t, 'zh')).toContain('play.playerTurn')
    expect(entryLabel({ role: 'gm', current: true, turn: 3 }, t, 'zh')).toContain('play.currentScene')
    expect(entryLabel({ role: 'system' }, t, 'zh')).toBe('play.system')
    expect(entryLabel({ role: 'unknown' }, t, 'zh')).toBe('')
  })
})
