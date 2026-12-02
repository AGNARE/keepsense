/** Скриншоты расчёта COCOMO на сайте softwarecost.org: ввод и результат. */
import { chromium } from 'playwright'
import { mkdirSync, writeFileSync } from 'node:fs'

const OUT = 'C:/Users/Tima/Projects/keepsense/docs/report-assets'
mkdirSync(OUT, { recursive: true })
const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1280, height: 1400 }, deviceScaleFactor: 2 })

await page.goto('http://softwarecost.org/tools/COCOMO/', { waitUntil: 'load', timeout: 60000 })
await page.waitForTimeout(1200)
await page.screenshot({ path: `${OUT}/cocomo-01-top.png`, clip: { x: 0, y: 0, width: 1280, height: 420 } })

await page.fill('input[name="new_size"]', '12800')
await page.fill('input[name="software_labor_cost_per_PM"]', '400')
for (const [name, value] of [['team', 'High'], ['rely', 'Nominal']]) {
  const select = page.locator(`select[name="${name}"]`)
  if (await select.count()) await select.selectOption(value).catch(() => {})
}
await page.screenshot({ path: `${OUT}/cocomo-02-inputs.png`, clip: { x: 0, y: 0, width: 1280, height: 780 } })

await page.click('input[name="submit2"]')
await page.waitForTimeout(2500)
const bodyText = await page.locator('body').innerText()
writeFileSync(`${OUT}/cocomo-result.txt`, bodyText, 'utf8')
await page.screenshot({ path: `${OUT}/cocomo-03-result.png`, fullPage: true })

const start = bodyText.indexOf('Results')
console.log(bodyText.slice(start, start + 1200).replace(/\n+/g, ' | '))
await browser.close()
