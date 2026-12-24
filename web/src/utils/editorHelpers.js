/** 编辑器纯工具：JSON 语法错误定位、文件树、帮助文案与格式化。 */

export function parseJsonSyntaxError(path, text) {
  if (!path?.endsWith('.json')) return null
  if (!text || !text.trim()) return null
  try {
    JSON.parse(text)
    return null
  } catch (e) {
    const msg = String(e?.message || e)
    let line = 0
    let col = 0
    let m = msg.match(/position\s+(\d+)/i)
    if (m) {
      const pos = Math.max(0, Math.min(Number(m[1]), text.length))
      const before = text.slice(0, pos)
      const parts = before.split('\n')
      line = parts.length
      col = parts[parts.length - 1].length + 1
    } else {
      m = msg.match(/line\s+(\d+)\s+column\s+(\d+)/i)
      if (m) {
        line = Number(m[1])
        col = Number(m[2])
      }
    }
    return { line, col, message: msg }
  }
}

export function formatTime(iso, locale) {
  if (!iso) return ''
  try {
    return new Date(iso).toLocaleTimeString(locale === 'en' ? 'en-US' : 'zh-CN', {
      hour: '2-digit', minute: '2-digit', second: '2-digit'
    })
  } catch (e) {
    return ''
  }
}

export function formatBytes(n) {
  if (n == null) return ''
  if (n < 1024) return `${n} B`
  return `${(n / 1024).toFixed(1)} KB`
}

export function prettyJson(value) {
  try {
    return JSON.stringify(value, null, 2)
  } catch (e) {
    return String(value)
  }
}

export function toolArgsPreview(args) {
  try {
    const s = JSON.stringify(args || {})
    return s.length > 120 ? s.slice(0, 120) + '…' : s
  } catch (e) {
    return ''
  }
}

export function countTreeFiles(node) {
  return (node.children || []).reduce((n, c) => n + (c.type === 'folder' ? countTreeFiles(c) : 1), 0)
}

export function sortTreeChildren(node) {
  if (!node.children) return
  node.children.sort((a, b) => {
    if (a.type !== b.type) return a.type === 'folder' ? -1 : 1
    return a.name.localeCompare(b.name)
  })
  for (const c of node.children) if (c.type === 'folder') sortTreeChildren(c)
  if (node.type === 'folder') node.count = countTreeFiles(node)
}

export function buildFileTree(files) {
  const root = { type: 'folder', name: '', path: '', children: [] }
  const folders = new Map([['', root]])
  for (const f of files || []) {
    const parts = String(f.path || '').split('/').filter(Boolean)
    if (!parts.length) continue
    let parent = root
    let parentPath = ''
    for (let i = 0; i < parts.length - 1; i++) {
      const segment = parts[i]
      const curPath = parentPath ? `${parentPath}/${segment}` : segment
      let node = folders.get(curPath)
      if (!node) {
        node = { type: 'folder', name: segment, path: curPath, children: [] }
        folders.set(curPath, node)
        parent.children.push(node)
      }
      parent = node
      parentPath = curPath
    }
    parent.children.push({
      type: 'file',
      name: parts[parts.length - 1],
      path: f.path,
      size: f.size,
      modified: f.modified
    })
  }
  sortTreeChildren(root)
  return root.children
}

export function buildFileTreeRows(tree, collapsedFolders) {
  const rows = []
  const walk = (nodes, depth) => {
    for (const node of nodes) {
      if (node.type === 'folder') {
        const isOpen = !collapsedFolders?.[node.path]
        rows.push({ ...node, depth, isOpen })
        if (isOpen) walk(node.children, depth + 1)
      } else {
        rows.push({ ...node, depth })
      }
    }
  }
  walk(tree || [], 0)
  return rows
}

export function fileHelp(path, t) {
  if (!path) return t('editor.fileHelp.noFile')
  if (path === 'scenario.json') return t('editor.fileHelp.scenario')
  if (path === 'world/world.json') return t('editor.fileHelp.world')
  if (path === 'world/overview.md') return t('editor.fileHelp.worldOverview')
  if (/^world\/regions\/[^/]+\.json$/.test(path)) return t('editor.fileHelp.regionJson')
  if (/^world\/factions\/[^/]+\.json$/.test(path)) return t('editor.fileHelp.factionJson')
  if (path.startsWith('world/regions/')) return t('editor.fileHelp.regionDoc')
  if (path.startsWith('world/factions/')) return t('editor.fileHelp.factionDoc')
  if (path.startsWith('world/items/')) return t('editor.fileHelp.itemDoc')
  if (/^characters\/[^/]+\/public\.json$/.test(path)) return t('editor.fileHelp.characterPublic')
  if (/^characters\/[^/]+\/secret\.json$/.test(path)) return t('editor.fileHelp.characterSecret')
  if (/^characters\/[^/]+\/relations\.jsonl$/.test(path)) return t('editor.fileHelp.characterRelations')
  if (/^arcs\/[^/]+\/arc\.json$/.test(path)) return t('editor.fileHelp.arc')
  if (/^arcs\/[^/]+\/cause\.md$/.test(path)) return t('editor.fileHelp.arcCause')
  if (/^arcs\/[^/]+\/truth\.md$/.test(path)) return t('editor.fileHelp.arcTruth')
  if (path.startsWith('templates/')) return t('editor.fileHelp.template')
  if (path.startsWith('prompts/')) return t('editor.fileHelp.promptExtra')
  return t('editor.fileHelp.other')
}

export function buildGuideItems(t) {
  return [
    { file: 'scenario.json', required: true, desc: t('editor.fileHelp.scenario') },
    { file: 'world/world.json', required: true, desc: t('editor.fileHelp.world') },
    { file: 'world/regions/<id>.json', required: false, desc: t('editor.fileHelp.regionJson') },
    { file: 'world/factions/<id>.json', required: false, desc: t('editor.fileHelp.factionJson') },
    { file: 'world/overview.md', required: false, desc: t('editor.fileHelp.worldOverview') },
    { file: 'world/regions/<id>.md', required: false, desc: t('editor.fileHelp.regionDoc') },
    { file: 'world/factions/<id>.md', required: false, desc: t('editor.fileHelp.factionDoc') },
    { file: 'world/items/<key>.md', required: false, desc: t('editor.fileHelp.itemDoc') },
    { file: 'characters/<id>/public.json', required: true, desc: t('editor.fileHelp.characterPublic') },
    { file: 'characters/<id>/secret.json', required: true, desc: t('editor.fileHelp.characterSecret') },
    { file: 'characters/<id>/relations.jsonl', required: true, desc: t('editor.fileHelp.characterRelations') },
    { file: 'arcs/<id>/arc.json', required: true, desc: t('editor.fileHelp.arc') },
    { file: 'arcs/<id>/cause.md', required: false, desc: t('editor.fileHelp.arcCause') },
    { file: 'arcs/<id>/truth.md', required: false, desc: t('editor.fileHelp.arcTruth') },
    { file: 'templates/<name>.json', required: false, desc: t('editor.fileHelp.template') },
    { file: 'prompts/<name>.txt', required: false, desc: t('editor.fileHelp.promptExtra') }
  ]
}

export function agentStatusLabel(status, t) {
  return t(`editor.chat.status.${status || 'idle'}`)
}

export function draftValidationLabel(d, t) {
  const v = d?.lastValidation || {}
  if (!v.checkedAt) return t('editor.draftValidation.unchecked')
  if (v.valid) return t('editor.draftValidation.valid')
  return t('editor.draftValidation.errors', { n: v.errorCount ?? 0 })
}
