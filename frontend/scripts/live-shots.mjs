import { chromium } from 'playwright'
import { mkdirSync } from 'node:fs'

const BASE = process.env.BASE ?? 'http://127.0.0.1:8081/app'
const OUT = process.env.SHOTS_DIR ?? 'C:/Users/Tima/AppData/Local/Temp/keepsense-live'
mkdirSync(OUT, { recursive: true })

const [email, password] = [process.env.LOGIN ?? 'hr@keepsense.demo', process.env.PASSWORD ?? 'Str0ngPassw0rd!']

const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 1440, height: 960 }, locale: 'ru-RU' })
const page = await context.newPage()

await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
await page.fill('#email', email)
await page.fill('#password', password)
await page.click('button[type=submit]')
await page.waitForURL(/\/app\/($|\?|#)/, { timeout: 20000 }).catch(() => {})
await page.waitForTimeout(1200)

const shots = [
  ['01-queue', '/'],
  ['02-radar', '/risk'],
  ['03-actions', '/actions'],
  ['04-budget', '/system/budget'],
  ['05-outcomes', '/metrics/outcomes'],
  ['06-people', '/people'],
  ['07-users', '/system/users'],
  ['08-settings', '/system/settings'],
]

for (const [name, path] of shots) {
  await page.goto(`${BASE}${path}`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(900)
  await page.screenshot({ path: `${OUT}/${name}.png`, fullPage: false })
  console.log('shot', name)
}

// Карточка сотрудника: берём первого из списка
await page.goto(`${BASE}/people`, { waitUntil: 'networkidle' })
await page.waitForTimeout(800)
const first = page.locator('table tbody tr a').first()
if (await first.count()) {
  await first.click()
  await page.waitForTimeout(1200)
  await page.screenshot({ path: `${OUT}/09-employee.png` })
  await page.goto(`${page.url().split('?')[0]}?tab=signals`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(1200)
  await page.screenshot({ path: `${OUT}/10-signals.png` })
}

await browser.close()
console.log('done', OUT)
