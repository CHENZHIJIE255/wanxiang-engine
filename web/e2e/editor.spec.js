import { test, expect } from '@playwright/test'

function collectPageErrors(page) {
  const errors = []
  page.on('pageerror', err => errors.push(String(err?.message || err)))
  return errors
}

function json(route, obj) {
  return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(obj) })
}

async function mockEditorApi(page, { valid = false } = {}) {
  let revision = 1
  const savedBodies = []
  const publishBodies = []
  const fileContents = {
    'scenario.json': '{"scenarioId":"e2e","name":"E2E Draft","language":"zh-CN"}\n',
    'world/world.json': '{"name":"World","regions":{"r_room":{"name":"Room"}}}\n'
  }
  const draft = () => ({
    draftId: 'd1',
    name: 'E2E 编辑器草稿',
    language: 'zh-CN',
    revision,
    createdAt: '2026-01-01T00:00:00Z',
    updatedAt: '2026-01-01T00:00:00Z',
    lastValidation: {},
    files: [
      { path: 'scenario.json', size: fileContents['scenario.json'].length },
      { path: 'world/world.json', size: fileContents['world/world.json'].length }
    ],
    references: [{ id: 'ref1', name: 'notes.md', size: 12 }]
  })

  await page.route('**/api/**', async route => {
    const req = route.request()
    const url = new URL(req.url())
    const path = url.pathname
    const method = req.method()
    if (path === '/api/scenarios') return json(route, [])
    if (path === '/api/editor/preview') return json(route, { preview: false })
    if (path === '/api/editor/drafts' && method === 'GET') return json(route, [draft()])
    if (path === '/api/editor/drafts' && method === 'POST') {
      return json(route, { ...draft(), draftId: 'd2', name: 'Created E2E' })
    }
    if (path === '/api/editor/drafts/d1' && method === 'GET') return json(route, draft())
    if (path === '/api/editor/drafts/d1/files' && method === 'GET') return json(route, draft().files)
    if (path === '/api/editor/drafts/d1/file' && method === 'GET') {
      const filePath = url.searchParams.get('path')
      return json(route, { exists: filePath in fileContents, content: fileContents[filePath] || '' })
    }
    if (path === '/api/editor/drafts/d1/file' && method === 'POST') {
      const body = req.postDataJSON()
      savedBodies.push(body)
      revision = 2
      fileContents[body.path] = body.content
      return json(route, { revision })
    }
    if (path === '/api/editor/drafts/d1/validate' && method === 'POST') {
      return json(route, valid
        ? { valid: true, errorCount: 0, warningCount: 0, errors: [], warnings: [] }
        : {
            valid: false, errorCount: 1, warningCount: 0,
            errors: [{ path: 'scenario.json', field: 'name', message: '缺少名称' }],
            warnings: []
          })
    }
    if (path === '/api/editor/drafts/d1/mentions') {
      return json(route, [{ type: 'region', id: 'r_room', label: 'Room' }])
    }
    if (path === '/api/editor/drafts/d1/sessions') return json(route, [])
    if (path === '/api/editor/drafts/d1/revisions') {
      return json(route, {
        currentRevision: revision,
        revisions: [
          { revision: 1, summary: 'create draft', time: '2026-01-01T00:00:00Z', author: 'system' },
          { revision: 2, summary: 'update scenario.json', time: '2026-01-01T00:02:00Z', author: 'user' }
        ]
      })
    }
    if (path === '/api/editor/drafts/d1/revisions/2/diff') {
      return json(route, {
        revision: 2,
        previousRevision: 1,
        summary: 'update scenario.json',
        author: 'user',
        changes: [{
          path: 'scenario.json',
          status: 'modified',
          additions: 1,
          deletions: 0,
          truncated: false,
          lines: [{ type: 'add', oldLine: null, newLine: 2, text: '"name": "Updated"' }]
        }]
      })
    }
    if (path === '/api/editor/drafts/d1/references/content') {
      return json(route, { name: url.searchParams.get('name'), content: 'Reference body' })
    }
    if (path === '/api/editor/drafts/d1/publish' && method === 'POST') {
      const body = req.postDataJSON()
      publishBodies.push(body)
      return json(route, {
        published: true,
        id: 'e2e_published',
        name: body.name || 'E2E Published',
        draftDeleted: false,
        keptDraft: true
      })
    }
    return json(route, {})
  })
  return { savedBodies, publishBodies, fileContents }
}

test('editor workspace renders split panels, saves edited file and shows validation/diff modals', async ({ page }) => {
  const mock = await mockEditorApi(page)
  const errors = collectPageErrors(page)
  await page.goto('/#editor')
  await expect(page.locator('.editor-screen')).toBeVisible()
  await expect(page.locator('.editor-side')).toBeVisible()
  await expect(page.locator('.editor-main')).toBeVisible()
  await expect(page.locator('.editor-chat')).toBeVisible()
  await expect(page.locator('.editor-side')).toContainText('E2E 编辑器草稿')
  await expect(page.locator('.editor-side')).toContainText('scenario.json')
  await expect(page.locator('.editor-side')).toContainText('world.json')
  await expect(page.locator('.file-title')).toContainText('scenario.json')

  const codeEditor = page.locator('.cm-content')
  await expect(codeEditor).toBeVisible()
  await codeEditor.click()
  await page.keyboard.press('Control+End')
  await page.keyboard.type('\n')
  await expect(page.locator('.save-status')).toContainText('未保存')
  await page.locator('.file-toolbar button').filter({ hasText: '保存' }).click()

  await expect(page.locator('.editor-subtitle')).toContainText('rev 2')
  await expect(page.locator('.validation-panel')).toContainText('缺少名称')
  expect(mock.savedBodies).toHaveLength(1)
  expect(mock.savedBodies[0].path).toBe('scenario.json')
  expect(mock.savedBodies[0].content).toContain('\n')

  await page.locator('.file-row').filter({ hasText: 'world.json' }).click()
  await expect(page.locator('.file-title')).toContainText('world/world.json')

  await page.locator('.revision-row .icon-btn').first().click()
  const modal = page.locator('.n-modal')
  await expect(modal).toContainText('修订差异：r1 → r2')
  await expect(modal).toContainText('scenario.json')
  await expect(modal).toContainText('"name": "Updated"')
  await modal.locator('.modal-actions button').click()

  await page.locator('.file-toolbar button').filter({ hasText: '文件说明' }).click()
  await expect(page.locator('.n-modal')).toContainText('剧本文件说明（给作者）')
  await page.locator('.n-modal .modal-actions button').click()

  await page.locator('.ref-name').first().click()
  await expect(page.locator('.n-modal')).toContainText('Reference body')
  await page.locator('.n-modal .modal-actions button').last().click()

  await page.getByRole('button', { name: '地区', exact: true }).click()
  await expect(page.locator('.n-modal')).toContainText('新建地区')
  await page.locator('.n-modal button').filter({ hasText: '取消' }).click()

  await page.locator('.editor-side button').filter({ hasText: '酒馆互操作' }).click()
  await expect(page.locator('.n-modal')).toContainText('导入 / 导出 SillyTavern 内容')
  await page.locator('.n-modal .modal-actions button').click()

  await page.locator('.editor-topbar button').filter({ hasText: '新建草稿' }).click()
  await expect(page.locator('.n-modal')).toContainText('创建方式')
  await page.locator('.n-modal button').filter({ hasText: '取消' }).click()

  expect(errors).toEqual([])
})

test('editor publish flow validates and submits publish form from split modal', async ({ page }) => {
  const mock = await mockEditorApi(page, { valid: true })
  const errors = collectPageErrors(page)
  await page.goto('/#editor')
  await expect(page.locator('.editor-topbar')).toBeVisible()
  await page.locator('.editor-topbar button').filter({ hasText: '发布' }).click()
  const modal = page.locator('.n-modal')
  await expect(modal).toContainText('发布为新剧本')
  await modal.locator('.n-input input').first().fill('E2E Published')
  const publishResponse = page.waitForResponse(r => r.url().includes('/publish') && r.request().method() === 'POST')
  await modal.locator('button').filter({ hasText: '确认发布' }).click()
  await publishResponse
  await expect(page.locator('.published-banner')).toContainText('E2E Published')
  expect(mock.publishBodies).toHaveLength(1)
  expect(mock.publishBodies[0].name).toBe('E2E Published')
  expect(errors).toEqual([])
})
