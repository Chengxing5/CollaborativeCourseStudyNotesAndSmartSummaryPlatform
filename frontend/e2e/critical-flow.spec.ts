import { expect, test } from '@playwright/test'

/**
 * 核心闭环 E2E：注册 → 建课 → 写笔记 → 搜索。
 * 运行前需启动完整环境（docker compose up -d）：
 *   npx playwright install chromium
 *   npx playwright test
 */
const stamp = Date.now()
const email = `e2e_${stamp}@example.com`
const password = 'E2ePassword!123'
const nickname = `同学${stamp.toString().slice(-4)}`

test.describe.configure({ mode: 'serial' })

test('注册并进入课程页', async ({ page }) => {
  await page.goto('/register')
  await page.getByPlaceholder('昵称').fill(nickname)
  await page.getByPlaceholder('you@example.com').fill(email)
  await page.getByPlaceholder('至少 8 位').fill(password)
  await page.getByRole('button', { name: '注册' }).click()
  await expect(page.getByText('我的课程')).toBeVisible()
})

test('创建课程并可进入详情', async ({ page }) => {
  await page.goto('/login')
  await page.getByPlaceholder('you@example.com').fill(email)
  await page.getByPlaceholder('密码').fill(password)
  await page.getByRole('button', { name: '登录' }).click()
  await expect(page.getByText('我的课程')).toBeVisible()

  await page.getByRole('button', { name: '新建课程' }).click()
  await page.getByPlaceholder('课程名称').fill(`E2E 课程 ${stamp}`)
  await page.getByRole('dialog').getByRole('button', { name: '创建' }).click()
  await expect(page.getByText('邀请码')).toBeVisible()
  await expect(page.getByText('笔记', { exact: true })).toBeVisible()
})

test('创建笔记后可搜索', async ({ page }) => {
  await page.goto('/login')
  await page.getByPlaceholder('you@example.com').fill(email)
  await page.getByPlaceholder('密码').fill(password)
  await page.getByRole('button', { name: '登录' }).click()

  await page.getByText(`E2E 课程 ${stamp}`).click()
  await page.getByRole('button', { name: '新建笔记' }).click()
  await page.getByPlaceholder('笔记标题').fill(`数据结构笔记 ${stamp}`)
  await page.getByRole('dialog').getByRole('button', { name: '创建并编辑' }).click()
  await expect(page.locator('.tiptap-editor')).toBeVisible()

  await page.goto('/search')
  await page.getByPlaceholder('输入关键词，支持中文全文检索').fill('数据结构')
  await page.getByRole('button', { name: '搜索' }).click()
  await expect(page.locator('.result-title').first()).toContainText('数据结构')
})
