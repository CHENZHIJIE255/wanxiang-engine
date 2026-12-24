import { test, expect } from '@playwright/test'

function collectPageErrors(page) {
  const errors = []
  page.on('pageerror', err => errors.push(String(err?.message || err)))
  return errors
}

function json(route, obj) {
  return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(obj) })
}

async function mockPlayApi(page) {
  const decisions = []
  const state = {
    slot: 'slot1',
    clock: { day: 1, hour: 8, minute: 0 },
    location: 'r_room',
    playerId: 'c_hero',
    data: {
      turnNo: 0,
      nodeOrd: 0,
      inventory: [{ name: 'Notebook', count: 1 }],
      npcStatus: { Alice: 'free' },
      location: 'Room',
      partyStatus: {}
    },
    actors: 1,
    events: 0,
    memories: 0,
    goals: [{ id: 'g1', text: 'Find the truth' }],
    pendingProposals: [{
      id: 'p1',
      from: 'Alice',
      topic: 'Help me',
      argument: 'Please check the door.',
      offer: 'A key',
      suggestedGoal: 'Open the door',
      suggestedSteps: ['Take key', 'Open door']
    }],
    outgoingProposals: [{ id: 'op1', to: 'Bob', topic: 'Meet later', suggestedGoal: 'Meet at noon' }],
    privateMessages: [{ id: 'pm1', fromName: 'Alice', text: 'Meet me at the gate.' }],
    privateTargets: [{ name: 'Alice', role: 'Guide', status: 'free' }]
  }
  await page.route('**/api/**', async route => {
    const req = route.request()
    const path = new URL(req.url()).pathname
    if (path === '/api/health') return json(route, { status: 'ok', llm: 'mock', model: 'mock', configured: true })
    if (path === '/api/meta') return json(route, {
      name: 'Mock Scenario',
      nodes: 2,
      locations: { r_root: 'World', r_room: 'Room' },
      regionParents: { r_room: 'r_root' },
      endings: {}
    })
    if (path === '/api/turn/status') return json(route, { running: false })
    if (path === '/api/scene') return json(route, {
      turnNo: 0,
      finished: false,
      scene: 'Opening scene.',
      narration: 'Opening scene.',
      options: [{ kind: 'talk', text: 'Inspect the room' }],
      history: [],
      legacyNoOptions: false
    })
    if (path === '/api/state') return json(route, state)
    if (path === '/api/events') return json(route, [{ id: 'e1', hour: 8, minute: 5, summary: 'A knock at the door.' }])
    if (path === '/api/snapshots') return json(route, { currentTurn: 0, availableSteps: 1, maxSteps: 10, snapshots: [] })
    if (path === '/api/facts') return json(route, {
      facts: ['The room smells of smoke.'],
      clues: [{ id: 'c1', content: 'Muddy footprints lead outside.' }],
      people: [{ name: 'Bob', role: 'Smith', aliases: ['Blacksmith'], regionPath: ['World', 'Room'] }],
      threats: [{ name: 'Fog', step: 1, total: 3, current: 'Rising', next: 'Covers the street' }],
      sideQuests: [{ id: 'q1', title: 'Find the key', status: 'active', goal: 'Open the chest', steps: ['Search the room'] }]
    })
    if (path === '/api/memories') return json(route, [{ id: 'm1', time: 'Day 1', emotion: 'tense', note: 'Remember to check the lock.' }])
    if (path === '/api/impressions') return json(route, {
      observer: 'c_hero',
      impressions: { c_alice: { knownAs: 'Alice', attitude: 'friendly', knowsIdentity: true, knowsSecretIds: ['s1'], summary: 'Seems trustworthy.' } }
    })
    if (path === '/api/codex') return json(route, {
      currentId: 'r_room',
      regions: [{ id: 'r_room', name: 'Room', current: true, path: ['World', 'Room'], currency: 'Coin', commonKnowledge: ['There is an old clock.'] }],
      factions: [{ id: 'f1', name: 'Night Guild', commonKnowledge: ['Watches the gates.'] }],
      items: [{ name: 'Brass key', count: 1, description: 'A small brass key.' }],
      people: []
    })
    if (path === '/api/editor/preview') return json(route, { preview: false })
    if (path === '/api/saves') return json(route, { slots: [], current: { turnNo: 0 }, preview: false })
    if (path === '/api/proposals/p1/decision' && req.method() === 'POST') {
      decisions.push(req.postDataJSON())
      state.pendingProposals = []
      return json(route, { decided: true })
    }
    if (path === '/api/turn/stream' && req.method() === 'POST') {
      const result = {
        narration: 'You found a hidden note.',
        options: [{ kind: 'talk', text: 'Read it' }],
        clock: { day: 1, hour: 8, minute: 10 },
        turnNo: 1,
        nodeOrd: 0,
        finished: false,
        facts: [],
        events: [],
        scheduledEvents: [],
        lookups: []
      }
      const sse = 'event: result\ndata: ' + JSON.stringify(result) + '\n\n'
      return route.fulfill({ status: 200, headers: { 'content-type': 'text/event-stream' }, body: sse })
    }
    return json(route, [])
  })
  return { decisions, state }
}

test('play view split panels render side data and resolve pending proposals', async ({ page }) => {
  const mock = await mockPlayApi(page)
  const errors = collectPageErrors(page)
  await page.goto('/#play')
  await expect(page.locator('.play-screen')).toBeVisible()
  await expect(page.locator('.story-log')).toContainText('Opening scene.')
  await expect(page.locator('.play-social-panels')).toContainText('Help me')
  await expect(page.locator('.play-social-panels')).toContainText('Meet me at the gate.')
  await expect(page.locator('.play-social-panels')).toContainText('Meet later')
  await expect(page.locator('.side-panel')).toContainText('Find the truth')
  await expect(page.locator('.side-panel')).toContainText('Notebook')

  const decisionResponse = page.waitForResponse(r => r.url().includes('/api/proposals/p1/decision'))
  await page.getByRole('button', { name: '接受', exact: true }).click()
  await decisionResponse
  await expect(page.locator('.play-social-panels')).not.toContainText('Help me')
  expect(mock.decisions).toHaveLength(1)
  expect(mock.decisions[0].decision).toBe('accepted')

  await page.locator('.side-tabs .n-tabs-tab').filter({ hasText: '记忆' }).click()
  await expect(page.locator('.side-panel')).toContainText('Remember to check the lock.')
  await page.locator('.side-tabs .n-tabs-tab').filter({ hasText: '印象' }).click()
  await expect(page.locator('.side-panel')).toContainText('Alice')
  await expect(page.locator('.side-panel')).toContainText('Seems trustworthy.')
  await page.locator('.side-tabs .n-tabs-tab').filter({ hasText: '线索' }).click()
  await expect(page.locator('.side-panel')).toContainText('There is an old clock.')
  await expect(page.locator('.side-panel')).toContainText('Brass key')
  await expect(page.locator('.side-panel')).toContainText('Find the key')
  await expect(page.locator('.side-panel')).toContainText('Bob')
  await page.locator('.side-tabs .n-tabs-tab').filter({ hasText: '事件' }).click()
  await expect(page.locator('.side-panel')).toContainText('A knock at the door.')

  expect(errors).toEqual([])
})

test('play input bar sends text, composer toggles and modals open', async ({ page }) => {
  await mockPlayApi(page)
  const errors = collectPageErrors(page)
  await page.goto('/#play')
  await expect(page.locator('.play-screen')).toBeVisible()
  await expect(page.locator('.input-row textarea')).toBeVisible()

  const input = page.locator('.input-row textarea')
  await input.fill('Look around')
  await page.locator('.input-row button').filter({ hasText: '发送' }).click()
  await expect(page.locator('.story-log')).toContainText('You found a hidden note.')
  await expect(page.locator('.option-chip').first()).toContainText('Read it')

  await page.locator('.input-row button').filter({ hasText: '提议' }).click()
  await expect(page.locator('.proposal-composer')).toBeVisible()
  await page.locator('.proposal-composer button').filter({ hasText: '发出提议' }).click()
  await expect(page.locator('.n-message')).toContainText('请选择 AI 角色')
  await page.locator('.proposal-composer button').filter({ hasText: '取消' }).click()
  await expect(page.locator('.proposal-composer')).toHaveCount(0)

  await page.locator('.rollback-card button').click()
  await expect(page.locator('.n-modal')).toContainText('回滚回合')
  await page.locator('.n-modal button').filter({ hasText: '取消' }).click()

  await page.locator('.play-topbar button').filter({ hasText: '存档' }).click()
  await expect(page.locator('.n-modal')).toBeVisible()

  expect(errors).toEqual([])
})
