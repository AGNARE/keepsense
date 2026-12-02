/** Единый набор скриншотов приложения для пояснительной записки. */
import { chromium } from 'playwright'
import { mkdirSync } from 'node:fs'

const BASE = 'http://127.0.0.1:8081/app'
const OUT = 'C:/Users/Tima/Projects/keepsense/docs/report-assets/shots'
mkdirSync(OUT, { recursive: true })

const browser = await chromium.launch()

async function session(email, password = 'Str0ngPassw0rd!') {
  const context = await browser.newContext({ viewport: { width: 1600, height: 1000 }, deviceScaleFactor: 2, locale: 'ru-RU' })
  const page = await context.newPage()
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.fill('#email', email)
  await page.fill('#password', password)
  await page.click('button[type=submit]')
  await page.waitForTimeout(2400)
  return { page, context }
}

async function shot(page, name, fullPage = false) {
  await page.waitForTimeout(1100)
  await page.screenshot({ path: `${OUT}/${name}.png`, fullPage })
  console.log('shot', name)
}

// ---------- владелец ----------
const owner = await session('owner@demo.test')
const page = owner.page

await page.goto(`${BASE}/`, { waitUntil: 'networkidle' })
await shot(page, '03-queue-owner')

await page.goto(`${BASE}/risk`, { waitUntil: 'networkidle' })
await shot(page, '04-risk-radar')
const personHref = await page.locator('table a[href*="/people/"]').first().getAttribute('href')
await page.goto(`http://127.0.0.1:8081${personHref}?tab=signals`, { waitUntil: 'networkidle' })
await shot(page, '05-employee-signals')

await page.goto(`${BASE}/actions`, { waitUntil: 'networkidle' })
await shot(page, '06-actions')
const actionHref = await page.locator('table a[href*="/actions/"]').first().getAttribute('href')
await page.goto(`http://127.0.0.1:8081${actionHref}`, { waitUntil: 'networkidle' })
await shot(page, '07-action-card')

await page.goto(`${BASE}/actions/new`, { waitUntil: 'networkidle' })
await shot(page, '08-action-form')

await page.goto(`${BASE}/system/budget`, { waitUntil: 'networkidle' })
await shot(page, '09-budget')

await page.goto(`${BASE}/metrics/outcomes`, { waitUntil: 'networkidle' })
await shot(page, '10-outcomes', true)

await page.goto(`${BASE}/system/model`, { waitUntil: 'networkidle' })
await shot(page, '11-model')

await page.goto(`${BASE}/system/settings`, { waitUntil: 'networkidle' })
await shot(page, '12-settings', true)

await page.goto(`${BASE}/system/import`, { waitUntil: 'networkidle' })
await shot(page, '13-import')

await page.goto(`${BASE}/system/audit`, { waitUntil: 'networkidle' })
await shot(page, '14-audit')

await page.goto(`${BASE}/metrics/product`, { waitUntil: 'networkidle' })
await shot(page, '15-metrics', true)

await page.goto(`${BASE}/me/data`, { waitUntil: 'networkidle' })
await shot(page, '16-my-data', true)

await page.goto(`${BASE}/me/rewards`, { waitUntil: 'networkidle' })
await shot(page, '17-my-rewards')

await page.goto(`${BASE}/one-on-ones`, { waitUntil: 'networkidle' })
await shot(page, '18-one-on-ones')
await owner.context.close()

// ---------- HR ----------
const hr = await session('hr@demo.test')
const hp = hr.page
await hp.goto(`${BASE}/`, { waitUntil: 'networkidle' })
await shot(hp, '19-queue-hr')

await hp.goto(`${BASE}/people`, { waitUntil: 'networkidle' })
await shot(hp, '20-people', true)

await hp.goto(`${BASE}/surveys?tab=manage`, { waitUntil: 'networkidle' })
await shot(hp, '21-surveys-manage', true)

await hp.goto(`${BASE}/time`, { waitUntil: 'networkidle' })
await shot(hp, '22-time')

await hp.goto(`${BASE}/projects`, { waitUntil: 'networkidle' })
await shot(hp, '23-projects')
const projectHref = await hp.locator('a[href^="/app/projects/"]').first().getAttribute('href')
if (projectHref) {
  await hp.goto(`http://127.0.0.1:8081${projectHref}`, { waitUntil: 'networkidle' })
  await shot(hp, '24-board')
}
await hr.context.close()

// ---------- сотрудник: опрос и задачи ----------
const employee = await session('pulse@demo.test')
const ep = employee.page
await ep.goto(`${BASE}/`, { waitUntil: 'networkidle' })
await shot(ep, '25-employee-queue')
const surveyHref = await ep.locator('a[href*="/surveys/"]').first().getAttribute('href')
if (surveyHref) {
  await ep.goto(`http://127.0.0.1:8081${surveyHref}`, { waitUntil: 'networkidle' })
  await shot(ep, '26-survey-fill', true)
}
await ep.goto(`${BASE}/me/tasks`, { waitUntil: 'networkidle' })
await shot(ep, '27-my-tasks')
await employee.context.close()

await browser.close()
console.log('done')
