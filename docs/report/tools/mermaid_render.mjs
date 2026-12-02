/** Рендер диаграмм Mermaid в PNG для пояснительной записки. */
import { chromium } from 'playwright'
import { readFileSync, mkdirSync, writeFileSync } from 'node:fs'

const OUT = 'C:/Users/Tima/Projects/keepsense/docs/report-assets'
mkdirSync(OUT, { recursive: true })
const mermaid = readFileSync('C:/Users/Tima/AppData/Local/Temp/ks/mermaid.min.js', 'utf8')

const diagrams = {
  'usecase': `flowchart LR
  subgraph actors_left[" "]
    E(["Сотрудник"])
    M(["Руководитель"])
  end
  subgraph system["KeepSense"]
    UC1["Пройти пульс-опрос"]
    UC2["Вести задачи и часы"]
    UC3["Смотреть радар рисков"]
    UC4["Предложить меру или премию"]
    UC5["Согласовать решение"]
    UC6["Управлять бюджетом"]
    UC7["Импортировать данные"]
    UC8["Смотреть результаты мер"]
    UC9["Настроить модель и пороги"]
  end
  subgraph actors_right[" "]
    H(["HR"])
    O(["Владелец"])
  end
  E --> UC1
  E --> UC2
  M --> UC2
  M --> UC3
  M --> UC4
  H --> UC3
  H --> UC5
  H --> UC7
  H --> UC9
  O --> UC5
  O --> UC6
  O --> UC8
  style actors_left fill:none,stroke:none
  style actors_right fill:none,stroke:none`,

  'class': `classDiagram
  class Organization {
    +UUID id
    +String name
    +String currency
    +short workDaysMask
  }
  class Employee {
    +UUID id
    +String fullName
    +Grade grade
    +UUID managerId
    +BigDecimal salary
  }
  class User {
    +UUID id
    +String email
    +Role role
    +UserStatus status
  }
  class Task {
    +UUID id
    +String title
    +TaskStatus status
    +double estimateHours
  }
  class RiskSnapshot {
    +int score
    +RiskLevel level
    +double coverage
    +String algorithm
  }
  class Recommendation {
    +RecoSegment segment
    +String text
  }
  class HrAction {
    +ActionType type
    +ActionStatus status
    +BigDecimal amount
  }
  class Budget {
    +BigDecimal amount
    +String currency
  }
  Organization "1" --> "*" Employee
  Employee "1" --> "0..1" User
  Employee "1" --> "*" Task
  Employee "1" --> "*" RiskSnapshot
  RiskSnapshot "1" --> "0..1" Recommendation
  Employee "1" --> "*" HrAction
  Budget "1" --> "*" HrAction`,

  'components': `flowchart TB
  subgraph client["Клиент"]
    SPA["SPA React + TypeScript"]
  end
  subgraph backend["Spring Boot (модульный монолит)"]
    API["REST API /api/v1"]
    SEC["Безопасность и AccessPolicy"]
    DOM["Модули: org, projects, signals, risk, reco, actions, surveys, oneonone, imports, analytics, audit, settings"]
    SCH["Планировщик задач"]
  end
  subgraph ml["ML-сервис"]
    SCORE["FastAPI /v1/score"]
    MODELS["Артефакты моделей joblib"]
  end
  DB[("PostgreSQL 16")]
  SPA -->|HTTPS JSON| API
  API --> SEC
  SEC --> DOM
  DOM -->|JDBC| DB
  DOM -->|HTTP X-Internal-Token| SCORE
  SCORE --> MODELS
  SCH --> DOM`,

  'deployment': `flowchart LR
  subgraph browser["Компьютер пользователя"]
    B["Браузер: SPA /app"]
  end
  subgraph server["Сервер приложения"]
    BE["Java 21 / Spring Boot :8080"]
    ML["Python 3.11+ / FastAPI :8001"]
  end
  DB[("PostgreSQL 16")]
  B -->|HTTPS, cookie-сессия| BE
  BE -->|JDBC| DB
  BE -->|HTTP, внутренняя сеть| ML`,

  'er': `erDiagram
  ORGANIZATION ||--o{ EMPLOYEE : "содержит"
  EMPLOYEE ||--o| USERS : "имеет"
  EMPLOYEE ||--o{ TASK : "исполняет"
  PROJECT ||--o{ TASK : "включает"
  EMPLOYEE ||--o{ SIGNAL_SNAPSHOT : "признаки"
  EMPLOYEE ||--o{ RISK_SNAPSHOT : "оценки"
  RISK_SNAPSHOT ||--o| RECOMMENDATION : "основание"
  EMPLOYEE ||--o{ HR_ACTION : "действия"
  BUDGET ||--o{ HR_ACTION : "резервирует"
  EMPLOYEE ||--o{ TIME_ENTRY : "часы"
  EMPLOYEE ||--o{ ABSENCE : "отсутствия"
  PULSE_ROUND ||--o{ PULSE_RESPONSE : "ответы"
  EMPLOYEE ||--o{ ONE_ON_ONE : "встречи"`,

  'riskflow': `flowchart TD
  A["Событие: задача, часы, оценка, опрос, 1:1"] --> B["Дебаунс 5 секунд"]
  B --> C["Расчёт семи признаков"]
  C --> D{"Покрытие не меньше порога?"}
  D -->|нет| E["Уровень «Нет оценки», балл не показывается"]
  D -->|да| F["Запрос в ML-сервис"]
  F -->|ошибка| G["Локальный расчёт по правилам (fallback)"]
  F -->|успех| H["Вероятность и вклады факторов"]
  G --> H
  H --> I["Балл и уровень по порогам организации"]
  I --> J["Снимок риска и текущая ссылка"]
  J --> K["Пересчёт рекомендации"]
  K --> L["Уведомление при высоком уровне"]`,

  'actionflow': `stateDiagram-v2
  [*] --> PROPOSED: предложение создано
  PROPOSED --> APPROVED: согласование
  PROPOSED --> REJECTED: отказ с комментарием
  PROPOSED --> CANCELLED: отмена
  APPROVED --> DONE: исполнение и итог
  APPROVED --> CANCELLED: отмена
  DONE --> [*]
  REJECTED --> [*]
  CANCELLED --> [*]`,
}

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1600, height: 1200 }, deviceScaleFactor: 2 })
writeFileSync(`${OUT}/mermaid.min.js`, mermaid, 'utf8')

for (const [name, source] of Object.entries(diagrams)) {
  const html = `<!doctype html><html lang="ru"><head><meta charset="utf-8">
  <style>
    body { margin: 0; padding: 24px; background: #ffffff; font-family: "Segoe UI", Arial, sans-serif; }
    .mermaid { font-size: 18px; }
    .mermaid text, .mermaid .nodeLabel, .mermaid .edgeLabel { font-family: "Segoe UI", Arial, sans-serif !important; }
  </style></head><body>
  <pre class="mermaid">${source.replace(/&/g, '&amp;').replace(/</g, '&lt;')}</pre>
  <script>${mermaid}</script>
  <script>
    mermaid.initialize({ startOnLoad: true, theme: 'neutral', securityLevel: 'loose',
      themeVariables: { fontFamily: 'Segoe UI, Arial, sans-serif', fontSize: '18px',
        primaryColor: '#eaf0ff', primaryBorderColor: '#1B4FA8', primaryTextColor: '#0B1626',
        lineColor: '#5b6676', secondaryColor: '#f5f7fb', tertiaryColor: '#ffffff' },
      flowchart: { curve: 'basis', nodeSpacing: 40, rankSpacing: 50 },
      classDiagram: { useMaxWidth: false } });
  </script>
  </body></html>`
  await page.setContent(html, { waitUntil: 'load' })
  await page.waitForTimeout(1800)
  const element = page.locator('.mermaid svg').first()
  await element.waitFor({ state: 'visible', timeout: 15000 })
  await element.screenshot({ path: `${OUT}/${name}.png` })
  const box = await element.boundingBox()
  console.log(name, Math.round(box.width), 'x', Math.round(box.height))
}

await browser.close()
console.log('done')
