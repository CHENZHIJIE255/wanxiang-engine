import { describe, expect, it } from 'vitest'
import {
  buildFileTree,
  buildFileTreeRows,
  countTreeFiles,
  formatBytes,
  parseJsonSyntaxError,
  prettyJson,
  toolArgsPreview
} from './editorHelpers.js'

describe('editorHelpers', () => {
  it('parses JSON syntax errors with position and ignores non-JSON files', () => {
    expect(parseJsonSyntaxError('world/overview.md', '{bad')).toBeNull()
    expect(parseJsonSyntaxError('scenario.json', '{"name": "ok"}')).toBeNull()
    const err = parseJsonSyntaxError('scenario.json', '{"name": }')
    expect(err).not.toBeNull()
    expect(err.message).toBeTruthy()
  })

  it('builds sorted file tree with folder counts and collapsed rows', () => {
    const files = [
      { path: 'world/world.json', size: 10 },
      { path: 'scenario.json', size: 5 },
      { path: 'world/regions/r1.json', size: 7 },
      { path: 'characters/c1/public.json', size: 3 }
    ]
    const tree = buildFileTree(files)
    expect(tree.map(n => n.name)).toEqual(['characters', 'world', 'scenario.json'])
    expect(countTreeFiles(tree[0])).toBe(1)
    expect(tree[1].count).toBe(2)
    const rows = buildFileTreeRows(tree, {})
    expect(rows[0]).toMatchObject({ type: 'folder', name: 'characters', depth: 0, isOpen: true })
    expect(rows[1]).toMatchObject({ type: 'folder', name: 'c1', path: 'characters/c1', depth: 1 })
    expect(rows[2]).toMatchObject({ type: 'file', path: 'characters/c1/public.json', depth: 2 })
    const collapsed = buildFileTreeRows(tree, { characters: true })
    expect(collapsed.some(r => r.path === 'characters/c1/public.json')).toBe(false)
    expect(collapsed.find(r => r.name === 'characters').isOpen).toBe(false)
  })

  it('formats sizes, pretty JSON and tool argument previews', () => {
    expect(formatBytes(null)).toBe('')
    expect(formatBytes(512)).toBe('512 B')
    expect(formatBytes(2048)).toBe('2.0 KB')
    expect(prettyJson({ a: 1 })).toBe('{\n  "a": 1\n}')
    expect(toolArgsPreview({ query: 'x'.repeat(200) })).toHaveLength(121)
  })
})
