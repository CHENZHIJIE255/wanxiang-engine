import { test, expect } from '@playwright/test'

function collectPageErrors(page) {
  const errors = []
  page.on('pageerror', err => errors.push(String(err?.message || err)))
  return errors
}

test('health endpoint responds and portal renders', async ({ page, request }) => {
  const health = await request.get('/api/health')
  expect(health.ok()).toBeTruthy()
  const body = await health.json()
  expect(body.status).toBe('ok')

  const errors = collectPageErrors(page)
  await page.goto('/')
  await expect(page.locator('.portal-screen')).toBeVisible()
  await expect(page.locator('.portal-body')).toBeVisible()
  expect(errors).toEqual([])
})

test('english locale renders portal without Chinese UI leakage', async ({ page }) => {
  const errors = collectPageErrors(page)
  await page.addInitScript(() => localStorage.setItem('wanxiang.lang', 'en'))
  await page.goto('/')
  await expect(page.locator('.portal-screen')).toContainText('Scenario Library')
  await expect(page.locator('.portal-screen')).not.toContainText('剧本库')
  expect(errors).toEqual([])
})

test('editor and play views mount without runtime errors', async ({ page, request }) => {
  const errors = collectPageErrors(page)
  let draftId = null
  try {
    // 全新 checkout 没有历史草稿，编辑器会正常显示空状态；这里显式创建一个草稿以验证编辑工作区挂载。
    const created = await request.post('/api/editor/drafts', {
      data: { mode: 'blank', name: 'E2E smoke draft', language: 'zh-CN' }
    })
    expect(created.ok()).toBeTruthy()
    draftId = (await created.json()).draftId
    expect(draftId).toBeTruthy()

    await page.goto('/#editor')
    await expect(page.locator('.editor-screen')).toBeVisible()
    await expect(page.locator('.editor-side')).toBeVisible()
    await expect(page.locator('.editor-chat')).toBeVisible()
    await expect(page.locator('.editor-main')).toBeVisible()

    await page.goto('/#play')
    await expect(page.locator('.play-screen')).toBeVisible()
    await expect(page.locator('.story-panel .story-log')).toBeVisible()
    await expect(page.locator('.side-panel')).toBeVisible()
    await expect(page.locator('.side-tabs')).toBeVisible()

    expect(errors).toEqual([])
  } finally {
    if (draftId) {
      await request.delete(`/api/editor/drafts/${draftId}`).catch(() => {})
    }
  }
})

test('play flow shows only final narration and ignores legacy token events', async ({ page }) => {
  let streamRequested = false
  await page.route('**/api/**', async route => {
    const req = route.request()
    const path = new URL(req.url()).pathname
    const json = (obj) => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(obj) })
    if (path === '/api/health') return json({ status: 'ok', engine: 'wanxiang', llm: 'mock', configured: true })
    if (path === '/api/meta') return json({ name: 'Mock Scenario', nodes: 1, locations: { r_room: 'Room' }, regionParents: {}, endings: {} })
    if (path === '/api/turn/status') return json({ running: false })
    if (path === '/api/scene') return json({
      turnNo: 0, finished: false, scene: 'Opening scene.', narration: 'Opening scene.',
      options: [{ kind: 'talk', text: 'Inspect the room' }], history: [], legacyNoOptions: false
    })
    if (path === '/api/state') return json({
      slot: 'slot1', clock: { day: 1, hour: 8, minute: 0 }, location: 'r_room', playerId: 'c_hero',
      data: { turnNo: 0, nodeOrd: 0, inventory: [], npcStatus: {}, location: 'Room', partyStatus: {} },
      actors: 1, events: 0, memories: 0, goals: [], pendingProposals: [], outgoingProposals: [],
      privateMessages: [], privateTargets: []
    })
    if (path === '/api/facts') return json({ facts: [], inventory: [], clues: [], people: [], threats: [], sideQuests: [] })
    if (path === '/api/impressions') return json({ observer: 'c_hero', impressions: {} })
    if (path === '/api/codex') return json({ currentId: '', regions: [], factions: [], items: [], people: [] })
    if (path === '/api/editor/preview') return json({ preview: false })
    if (path === '/api/snapshots') return json({ currentTurn: 0, availableSteps: 0, maxSteps: 10, snapshots: [] })
    if (path === '/api/turn/stream') {
      streamRequested = true
      const result = {
        narration: 'Validated final narration.', options: [{ kind: 'talk', text: 'Next step' }],
        clock: { day: 1, hour: 8, minute: 10 }, turnNo: 1, nodeOrd: 0, finished: false,
        facts: [], events: [], scheduledEvents: [], lookups: []
      }
      const sse = [
        'event: stage\ndata: {"stage":"narrative"}\n',
        'event: token\ndata: {"text":"UNAPPROVED_TOKEN"}\n',
        'event: result\ndata: ' + JSON.stringify(result) + '\n\n'
      ].join('\n')
      return route.fulfill({ status: 200, headers: { 'content-type': 'text/event-stream' }, body: sse })
    }
    return json([])
  })

  const errors = collectPageErrors(page)
  await page.goto('/#play')
  await expect(page.locator('.play-screen')).toBeVisible()
  await expect(page.locator('.option-chip').first()).toBeVisible()
  await page.locator('.option-chip').first().click()
  await expect(page.locator('.story-log')).toContainText('Validated final narration.')
  await expect(page.locator('.story-log')).not.toContainText('UNAPPROVED_TOKEN')
  await expect(page.locator('.option-chip').first()).toContainText('Next step')
  expect(streamRequested).toBe(true)
  expect(errors).toEqual([])
})
