import { chromium } from 'playwright'
import { mkdirSync } from 'node:fs'

const OUT = process.env.SHOTS_DIR ?? 'C:/Users/Tima/AppData/Local/Temp/keepsense-shots'
mkdirSync(OUT, { recursive: true })

const now = '2026-11-30T09:15:00Z'

const permissions = (codes) => codes.map((code) => ({ code, scope: code === 'survey.take' ? 'SELF' : 'ALL' }))

const hrMe = {
  user: { id: 'u-hr', fullName: 'Айгуль Осмонова', role: 'HR', employeeId: 'emp-hr', email: 'hr@tengir.kg' },
  organization: { name: 'Тенгир Групп', currency: 'KGS', timezone: 'Asia/Bishkek' },
  permissions: permissions([
    'employee.read',
    'employee.write',
    'salary.read',
    'risk.read',
    'reco.read',
    'action.read',
    'action.propose',
    'action.approve',
    'project.read',
    'project.manage',
    'task.read',
    'task.write',
    'timeentry.write',
    'absence.write',
    'user.manage',
    'org.settings.manage',
    'import.run',
    'audit.read',
    'metrics.read',
    'oneonone.read',
    'oneonone.manage',
    'survey.take',
  ]),
  features: { demo: false, mailEnabled: false },
  queueCounts: { toDecide: 4, toApprove: 2, overdue: 1 },
}

const managerMe = {
  ...hrMe,
  user: { id: 'u-mgr', fullName: 'Данияр Абдиев', role: 'MANAGER', employeeId: 'emp-mgr', email: 'mgr@tengir.kg' },
  permissions: permissions([
    'employee.read',
    'risk.read',
    'reco.read',
    'action.read',
    'action.propose',
    'project.read',
    'project.manage',
    'task.read',
    'task.write',
    'timeentry.write',
    'absence.write',
    'rating.write',
    'oneonone.read',
    'oneonone.manage',
    'survey.take',
  ]),
  queueCounts: { teamAttention: 3, myProposals: 2, rating: 3 },
}

const departments = [
  { id: 'dep-1', name: 'Аналитика', parentId: null },
  { id: 'dep-2', name: 'Разработка', parentId: null },
  { id: 'dep-3', name: 'Дизайн', parentId: null },
]

const people = [
  ['emp-1', 'Иван Петров', 'Аналитик', 'MIDDLE', 'ACTIVE', 21, '62000.00'],
  ['emp-2', 'Мария Ли', 'Ведущий дизайнер', 'LEAD', 'ACTIVE', 40, '98000.00'],
  ['emp-3', 'Азамат Осмонов', 'Разработчик', 'SENIOR', 'ACTIVE', 32, '115000.00'],
  ['emp-4', 'Елена Смирнова', 'Аналитик', 'JUNIOR', 'ON_LEAVE', 8, '45000.00'],
  ['emp-5', 'Бакыт Кадыров', 'Разработчик', 'MIDDLE', 'ACTIVE', 18, '82000.00'],
  ['emp-6', 'Нурлан Ким', 'Тестировщик', 'MIDDLE', 'ACTIVE', 14, '68000.00'],
  ['emp-7', 'Айнура Бекова', 'HR-специалист', 'SENIOR', 'ACTIVE', 26, '74000.00'],
  ['emp-8', 'Тимур Асанов', 'Разработчик', 'JUNIOR', 'LEFT', 4, '38000.00'],
].map(([id, fullName, position, grade, status, tenureMonths, salary]) => ({
  id,
  fullName,
  email: `${String(id).replace('emp-', 'person')}@tengir.kg`,
  departmentId: position === 'Аналитик' ? 'dep-1' : position === 'Разработчик' ? 'dep-2' : 'dep-3',
  departmentName: null,
  position,
  grade,
  managerId: 'emp-mgr',
  managerName: 'Данияр Абдиев',
  hireDate: '2023-06-12',
  salary,
  status,
  tenureMonths,
}))

const tasks = [
  {
    id: 't1',
    projectId: 'proj-1',
    projectName: 'Атлас',
    title: 'Собрать требования к дашборду',
    description: 'Интервью с руководителями и список метрик первого экрана.',
    assigneeId: 'emp-1',
    assigneeName: 'Иван Петров',
    priority: 'HIGH',
    estimateHours: 12,
    plannedStart: '2026-11-17',
    dueDate: '2026-12-04',
    status: 'IN_PROGRESS',
    reopenCount: 0,
    overdue: false,
    version: 3,
    createdAt: now,
    updatedAt: now,
  },
  {
    id: 't2',
    projectId: 'proj-1',
    projectName: 'Атлас',
    title: 'Прототип карточки сотрудника',
    description: 'Проверить сценарий «сигналы → рекомендация → действие».',
    assigneeId: 'emp-2',
    assigneeName: 'Мария Ли',
    priority: 'NORMAL',
    estimateHours: 20,
    plannedStart: '2026-11-20',
    dueDate: '2026-12-11',
    status: 'REVIEW',
    reopenCount: 1,
    overdue: false,
    version: 2,
    createdAt: now,
    updatedAt: now,
  },
  {
    id: 't3',
    projectId: 'proj-1',
    projectName: 'Атлас',
    title: 'API признаков: контракт и ошибки',
    description: 'Описать DTO признаков и коды ошибок для клиента.',
    assigneeId: 'emp-3',
    assigneeName: 'Азамат Осмонов',
    priority: 'CRITICAL',
    estimateHours: 16,
    plannedStart: '2026-11-10',
    dueDate: '2026-11-28',
    status: 'TODO',
    reopenCount: 0,
    overdue: true,
    version: 1,
    createdAt: now,
    updatedAt: now,
  },
  {
    id: 't4',
    projectId: 'proj-1',
    projectName: 'Атлас',
    title: 'Импорт часов из CSV',
    description: '',
    assigneeId: 'emp-5',
    assigneeName: 'Бакыт Кадыров',
    priority: 'LOW',
    estimateHours: 6,
    plannedStart: '2026-11-24',
    dueDate: '2026-12-02',
    status: 'DONE',
    reopenCount: 0,
    overdue: false,
    version: 4,
    createdAt: now,
    updatedAt: now,
  },
  {
    id: 't5',
    projectId: 'proj-1',
    projectName: 'Атлас',
    title: 'Ревью текстов пустых состояний',
    description: '',
    assigneeId: 'emp-2',
    assigneeName: 'Мария Ли',
    priority: 'NORMAL',
    estimateHours: 4,
    plannedStart: '2026-11-27',
    dueDate: '2026-12-01',
    status: 'TODO',
    reopenCount: 0,
    overdue: true,
    version: 1,
    createdAt: now,
    updatedAt: now,
  },
  {
    id: 't6',
    projectId: 'proj-1',
    projectName: 'Атлас',
    title: 'Нагрузка: правило расчёта ёмкости',
    description: '',
    assigneeId: 'emp-1',
    assigneeName: 'Иван Петров',
    priority: 'HIGH',
    estimateHours: 10,
    plannedStart: '2026-11-18',
    dueDate: '2026-12-08',
    status: 'IN_PROGRESS',
    reopenCount: 0,
    overdue: false,
    version: 5,
    createdAt: now,
    updatedAt: now,
  },
]

const project = {
  id: 'proj-1',
  name: 'Атлас',
  description: 'Внутренний портал руководителя: сигналы, рекомендации и действия по людям.',
  ownerId: 'emp-mgr',
  ownerName: 'Данияр Абдиев',
  plannedStart: '2026-11-10',
  plannedEnd: '2026-12-18',
  status: 'ACTIVE',
  members: [
    { employeeId: 'emp-1', fullName: 'Иван Петров' },
    { employeeId: 'emp-2', fullName: 'Мария Ли' },
    { employeeId: 'emp-3', fullName: 'Азамат Осмонов' },
    { employeeId: 'emp-5', fullName: 'Бакыт Кадыров' },
  ],
  totalTasks: 6,
  openTasks: 4,
  createdAt: now,
  updatedAt: now,
  version: 7,
}

const secondProject = {
  ...project,
  id: 'proj-2',
  name: 'Пульс 2.0',
  description: 'Перезапуск пульс-опроса: вопросы, расписание, агрегаты для руководителя.',
  ownerName: 'Айгуль Осмонова',
  plannedStart: '2026-12-01',
  plannedEnd: '2027-01-30',
  totalTasks: 3,
  openTasks: 3,
  members: [
    { employeeId: 'emp-2', fullName: 'Мария Ли' },
    { employeeId: 'emp-7', fullName: 'Айнура Бекова' },
  ],
}

const signals = {
  employeeId: 'emp-1',
  computedAt: now,
  features: {
    salary_ratio: 0.92,
    workload_index: 1.18,
    kpi_score: 76,
    tenure_months: 21,
    satisfaction: 0.55,
    missed_1on1_ratio: 0.25,
    overtime_ratio: 0.08,
  },
  measured: {
    salary_ratio: true,
    workload_index: true,
    kpi_score: true,
    tenure_months: true,
    satisfaction: true,
    missed_1on1_ratio: true,
    overtime_ratio: false,
  },
  coverage: 5,
  featureSchemaVersion: 1,
}

const risk = {
  employeeId: 'emp-1',
  score: 72,
  level: 'HIGH',
  coverage: 5,
  algorithm: 'RULES',
  modelVersion: 'rules-1',
  source: 'FALLBACK',
  computedAt: now,
  features: signals.features,
  measured: signals.measured,
  factors: [
    { feature: 'workload_index', value: 1.18, baseline: 0.7, contributionPp: 17, direction: 'UP' },
    { feature: 'kpi_score', value: 76, baseline: 60, contributionPp: -6, direction: 'DOWN' },
  ],
}

const recommendation = {
  employeeId: 'emp-1',
  segment: 'SUPPORT_PLAN',
  text: 'Нагрузка выше обычной, а KPI стабилен. Обсудите приоритеты на две недели и снимите часть задач с исполнителя.',
  suggestedActions: ['Разговор 1:1', 'Пересмотреть сроки', 'Поощрение уровня S'],
  kpi: 76,
  computedAt: now,
}

const queue = {
  role: 'HR',
  blocks: [
    {
      id: 'to-decide',
      title: 'Требуют решения',
      hint: 'Сотрудники с высоким уровнем внимания без активного действия.',
      count: 2,
      allTo: '/risk?level=HIGH',
      items: [
        {
          kind: 'employee',
          title: 'Иван Петров',
          subtitle: 'Нагрузка 1,18 · KPI 76 · покрытие 5 из 7',
          to: '/people/emp-1',
          badge: { label: 'Высокий', tone: 'danger' },
          meta: '72 балла',
        },
        {
          kind: 'employee',
          title: 'Азамат Осмонов',
          subtitle: 'Просроченная задача · переработки 0,08',
          to: '/people/emp-3',
          badge: { label: 'Средний', tone: 'warn' },
          meta: '54 балла',
        },
      ],
    },
    {
      id: 'to-approve',
      title: 'На согласование',
      count: 2,
      allTo: '/actions?tab=proposed',
      items: [
        {
          kind: 'action',
          title: 'Премия уровня M — Иван Петров',
          subtitle: 'Предложил Данияр Абдиев',
          to: '/actions/a-1',
          badge: { label: 'На согласовании', tone: 'brand' },
          meta: '2 дня',
        },
        {
          kind: 'action',
          title: 'Разговор 1:1 — Мария Ли',
          subtitle: 'Мера удержания без суммы',
          to: '/actions/a-2',
          badge: { label: 'На согласовании', tone: 'brand' },
          meta: '1 день',
        },
      ],
    },
    {
      id: 'overdue',
      title: 'Просрочено',
      count: 1,
      allTo: '/actions?tab=overdue',
      items: [
        {
          kind: 'action',
          title: 'Обучение — Азамат Осмонов',
          subtitle: 'Утверждено 12 ноября, срок 26 ноября',
          to: '/actions/a-3',
          badge: { label: 'Выполнено', tone: 'ok' },
          meta: '−4 дня',
        },
      ],
    },
  ],
  kpis: [
    { label: 'Высокий уровень сейчас', value: '4', hint: 'из 38 сотрудников' },
    { label: 'Решений за 7 дней', value: '62 %', hint: '8 из 13 предложений' },
    { label: 'Остаток бюджета', value: '248 000 KGS', hint: 'на IV квартал' },
  ],
}

const page = (items, size = 25) => ({ items, page: 0, size, total: items.length })

let currentMe = hrMe

const routes = [
  [/\/me$/, () => currentMe],
  [/\/notifications$/, () => [
    { id: 'n1', type: 'ACTION_TO_APPROVE', title: 'Новое предложение на согласование', body: 'Премия уровня M — Иван Петров', createdAt: now, link: '/app/actions/a-1' },
    { id: 'n2', type: 'RATING_REQUIRED', title: 'Нужна оценка за месяц', body: 'До 5 декабря — 3 сотрудника', createdAt: now },
  ]],
  [/\/home\/queue$/, () => queue],
  [/\/departments$/, () => departments],
  [/\/org$/, () => ({ name: 'Тенгир Групп', currency: 'KGS', timezone: 'Asia/Bishkek', workDaysMask: 62, workHoursPerDay: 8 })],
  [/\/employees\/emp-1\/signals$/, () => signals],
  [/\/employees\/emp-1\/tasks$/, () => page(tasks.slice(0, 4))],
  [/\/employees\/emp-1\/recommendation$/, () => recommendation],
  [/\/employees\/emp-2\/signals$/, () => ({ ...signals, employeeId: 'emp-2', coverage: 2, measured: { ...signals.measured, salary_ratio: false, workload_index: false, kpi_score: false, satisfaction: false, missed_1on1_ratio: false } })],
  [/\/employees\/emp-2$/, () => people[1]],
  [/\/employees\/emp-1$/, () => people[0]],
  [/\/employees$/, () => page(people)],
  [/\/projects\/proj-1\/board$/, () => ({
    project,
    columns: [
      { status: 'TODO', count: 2, tasks: tasks.filter((task) => task.status === 'TODO') },
      { status: 'IN_PROGRESS', count: 2, tasks: tasks.filter((task) => task.status === 'IN_PROGRESS') },
      { status: 'REVIEW', count: 1, tasks: tasks.filter((task) => task.status === 'REVIEW') },
      { status: 'DONE', count: 1, tasks: tasks.filter((task) => task.status === 'DONE') },
    ],
    total: tasks.length,
  })],
  [/\/projects\/proj-1\/timeline$/, () => ({
    project,
    from: '2026-11-10',
    to: '2026-12-18',
    groups: [
      {
        assigneeId: 'emp-1',
        assigneeName: 'Иван Петров',
        tasks: [
          { id: 't1', title: 'Собрать требования к дашборду', status: 'IN_PROGRESS', priority: 'HIGH', plannedStart: '2026-11-17', dueDate: '2026-12-04', overdue: false },
          { id: 't6', title: 'Нагрузка: правило расчёта ёмкости', status: 'IN_PROGRESS', priority: 'HIGH', plannedStart: '2026-11-18', dueDate: '2026-12-08', overdue: false },
        ],
      },
      {
        assigneeId: 'emp-2',
        assigneeName: 'Мария Ли',
        tasks: [
          { id: 't2', title: 'Прототип карточки сотрудника', status: 'REVIEW', priority: 'NORMAL', plannedStart: '2026-11-20', dueDate: '2026-12-11', overdue: false },
          { id: 't5', title: 'Ревью текстов пустых состояний', status: 'TODO', priority: 'NORMAL', plannedStart: '2026-11-27', dueDate: '2026-12-01', overdue: true },
        ],
      },
      {
        assigneeId: 'emp-3',
        assigneeName: 'Азамат Осмонов',
        tasks: [
          { id: 't3', title: 'API признаков: контракт и ошибки', status: 'TODO', priority: 'CRITICAL', plannedStart: '2026-11-10', dueDate: '2026-11-28', overdue: true },
        ],
      },
      {
        assigneeId: 'emp-5',
        assigneeName: 'Бакыт Кадыров',
        tasks: [
          { id: 't4', title: 'Импорт часов из CSV', status: 'DONE', priority: 'LOW', plannedStart: '2026-11-24', dueDate: '2026-12-02', overdue: false },
        ],
      },
    ],
  })],
  [/\/projects\/proj-1$/, () => project],
  [/\/projects$/, () => page([project, secondProject])],
  [/\/tasks\/t1$/, () => ({
    task: tasks[0],
    history: [
      { id: 'e1', type: 'CREATED', actorName: 'Данияр Абдиев', at: '2026-11-16T08:10:00Z' },
      { id: 'e2', type: 'ASSIGNEE_CHANGED', fromValue: 'Мария Ли', toValue: 'Иван Петров', actorName: 'Данияр Абдиев', at: '2026-11-17T09:40:00Z' },
      { id: 'e3', type: 'ESTIMATE_CHANGED', fromValue: '8', toValue: '12', actorName: 'Данияр Абдиев', at: '2026-11-18T11:05:00Z' },
      { id: 'e4', type: 'STATUS_CHANGED', fromValue: 'TODO', toValue: 'IN_PROGRESS', actorName: 'Иван Петров', at: '2026-11-20T07:30:00Z' },
    ],
  })],
  [/\/me\/tasks$/, () => page(tasks.filter((task) => task.assigneeId === 'emp-1'))],
  [/\/time-entries$/, () => page([
    { id: 'te-1', employeeId: 'emp-hr', date: '2026-11-30', hours: 8, source: 'MANUAL', createdAt: now, updatedAt: now, version: 1 },
    { id: 'te-2', employeeId: 'emp-hr', date: '2026-12-01', hours: 8, source: 'MANUAL', createdAt: now, updatedAt: now, version: 1 },
    { id: 'te-3', employeeId: 'emp-hr', date: '2026-12-02', hours: 7.5, source: 'TASK', taskTitle: 'Собрать требования', createdAt: now, updatedAt: now, version: 1 },
  ])],
  [/\/absences$/, () => page([
    { id: 'ab-1', employeeId: 'emp-hr', employeeName: 'Айгуль Осмонова', dateFrom: '2026-12-03', dateTo: '2026-12-04', type: 'VACATION', createdAt: now, updatedAt: now, version: 1 },
  ])],
  [/\/ratings$/, () => [
    { employeeId: 'emp-1', employeeName: 'Иван Петров', period: '2026-11-01', rating: 4, comment: 'Стабильно ведёт анализ, помогает команде.', updatedAt: now },
    { employeeId: 'emp-2', employeeName: 'Мария Ли', period: '2026-11-01', rating: 5, comment: '', updatedAt: now },
    { employeeId: 'emp-3', employeeName: 'Азамат Осмонов', period: '2026-11-01', rating: null, comment: '', updatedAt: now },
  ]],
  [/\/users$/, () => [
    { id: 'u-1', fullName: 'Айгуль Осмонова', email: 'hr@tengir.kg', role: 'HR', status: 'ACTIVE', lastLoginAt: now },
    { id: 'u-2', fullName: 'Данияр Абдиев', email: 'mgr@tengir.kg', role: 'MANAGER', status: 'ACTIVE', lastLoginAt: null },
    { id: 'u-3', fullName: 'Иван Петров', email: 'ivan@tengir.kg', role: 'EMPLOYEE', status: 'ACTIVE', lastLoginAt: now },
    { id: 'u-4', fullName: 'Елена Смирнова', email: 'elena@tengir.kg', role: 'EMPLOYEE', status: 'INVITED', lastLoginAt: null },
    { id: 'u-5', fullName: 'Тимур Асанов', email: 'timur@tengir.kg', role: 'EMPLOYEE', status: 'BLOCKED', lastLoginAt: now },
  ]],
  [/\/risk\/emp-1$/, () => risk],
  [/\/risk$/, () => page([risk])],
]

const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 1440, height: 980 }, locale: 'ru-RU' })
const pageObj = await context.newPage()

await pageObj.route('**/api/v1/**', async (route) => {
  const path = new URL(route.request().url()).pathname.replace('/api/v1', '')
  const match = routes.find(([re]) => re.test(path))
  if (!match) {
    await route.fulfill({ status: 404, contentType: 'application/json', body: JSON.stringify({ status: 404, code: 'NOT_FOUND', detail: 'Не найдено' }) })
    return
  }
  await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(match[1]()) })
})

const shots = [
  ['01-queue', '/app/', hrMe],
  ['02-people', '/app/people', hrMe],
  ['03-employee', '/app/people/emp-1', hrMe],
  ['04-signals', '/app/people/emp-1?tab=signals', hrMe],
  ['05-signals-gap', '/app/people/emp-2?tab=signals', hrMe],
  ['06-projects', '/app/projects', hrMe],
  ['07-board', '/app/projects/proj-1', hrMe],
  ['08-task-drawer', '/app/projects/proj-1/tasks/t1', hrMe],
  ['09-timeline', '/app/projects/proj-1/timeline', hrMe],
  ['10-time', '/app/time', hrMe],
  ['11-ratings', '/app/ratings', managerMe],
  ['12-users', '/app/system/users', hrMe],
  ['13-profile', '/app/profile', hrMe],
]

for (const [name, path, me] of shots) {
  currentMe = me
  await pageObj.goto(`http://localhost:4173${path}`, { waitUntil: 'networkidle' })
  await pageObj.waitForTimeout(350)
  await pageObj.screenshot({ path: `${OUT}/${name}.png`, fullPage: true })
  console.log('shot', name)
}

await browser.close()
console.log('done', OUT)
