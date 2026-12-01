import { describe, expect, it, vi } from 'vitest'
import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { Route, Routes } from 'react-router-dom'
import { http, HttpResponse } from 'msw'
import type {
  MeResponse,
  ModelCard,
  SettingsResponse,
  SurveyResultsDto,
} from '@/api/types'
import { SurveyFillPage } from '@/features/surveys/SurveyFillPage'
import { SurveysPage } from '@/features/surveys/SurveysPage'
import { OneOnOnesPage } from '@/features/oneonone/OneOnOnesPage'
import { SettingsPage } from '@/features/system/SettingsPage'
import { ModelPage } from '@/features/system/ModelPage'
import { ImportPage } from '@/features/system/ImportPage'
import { AuditPage } from '@/features/system/AuditPage'
import { MyDataPage } from '@/features/me/MyDataPage'
import { MyRewardsPage } from '@/features/me/MyRewardsPage'
import { renderWithAuth, mockMe, problem } from '@/test/utils'
import { employeeMe, hrMe, managerMe, server } from '@/test/server'

/** HR с полным набором прав этапов M5–M6: настройки, модель, аудит, опросы, пересчёт. */
const systemHrMe: MeResponse = {
  ...hrMe,
  permissions: [
    ...hrMe.permissions,
    { code: 'org.settings.manage', scope: 'ALL' },
    { code: 'model.select', scope: 'ALL' },
    { code: 'risk.recalculate', scope: 'ALL' },
    { code: 'audit.read', scope: 'ALL' },
    { code: 'metrics.read', scope: 'ALL' },
    { code: 'survey.manage', scope: 'ALL' },
    { code: 'survey.results.read', scope: 'ALL' },
    { code: 'budget.read', scope: 'ALL' },
  ],
}

const settingsResponse: SettingsResponse = {
  values: {
    'risk.lowThreshold': 33,
    'risk.highThreshold': 66,
    'risk.minCoverage': 4,
    'risk.algorithm': 'LOGREG',
    'kpi.weightTime': 0.5,
    'kpi.weightReopen': 0.2,
    'kpi.weightRating': 0.3,
    'reco.kpiHigh': 75,
    'reco.kpiMid': 50,
    'rewards.levelSPct': 5,
    'rewards.levelMPct': 10,
    'rewards.levelLPct': 15,
    'rewards.maxBonusPct': 30,
    'rewards.retentionMultiplier': 1,
    'rewards.hrApprovalLimit': 20000,
    'actions.slaReminderHours': 48,
    'actions.slaEscalationBusinessDays': 5,
    'surveys.minGroupSize': 5,
    'org.dataUsageNotice':
      'Ответы используются для расчёта признака «удовлетворённость» и агрегированных показателей. Индивидуальные ответы не показываются.',
  },
  risk: { lowThreshold: 33, highThreshold: 66, minCoverage: 4, algorithm: 'LOGREG' },
  kpi: { weightTime: 0.5, weightReopen: 0.2, weightRating: 0.3 },
  reco: { kpiHigh: 75, kpiMid: 50 },
  rewards: {
    levelSPct: '5.00',
    levelMPct: '10.00',
    levelLPct: '15.00',
    maxBonusPct: '30.00',
    retentionMultiplier: '1.00',
    hrApprovalLimit: '20000.00',
  },
  actions: { slaReminderHours: 48, slaEscalationBusinessDays: 5 },
  surveys: { minGroupSize: 5 },
}

const surveyRound = {
  round: {
    id: 'round-1',
    opensAt: '2026-11-24T09:00:00Z',
    closesAt: '2026-12-08T23:59:00Z',
    templateVersion: 1,
    noticeText:
      'Ответы используются для расчёта признака «удовлетворённость». Опрос не анонимный: ответы связаны с вами.',
    questions: [
      { id: 'q1', text: 'Мне комфортна моя рабочая нагрузка' },
      { id: 'q2', text: 'Я чувствую поддержку руководителя' },
    ],
  },
  answered: false,
  draft: false,
  answers: [],
}

describe('Пульс-опрос (UX-ST-5, S7)', () => {
  it('показывает текст о том, как используются ответы, и отправляет оценки', async () => {
    let payload: { answers?: { questionId: string; value: number }[]; draft?: boolean } | null = null
    server.use(
      http.get('/api/v1/surveys/current', () => HttpResponse.json(surveyRound)),
      http.post('/api/v1/surveys/round-1/answers', async ({ request }) => {
        payload = (await request.json()) as typeof payload
        return HttpResponse.json({ answered: true, draft: false, submittedAt: '2026-11-25T10:00:00Z' })
      }),
    )
    mockMe(employeeMe)

    renderWithAuth(
      <Routes>
        <Route path="/surveys/:roundId" element={<SurveyFillPage />} />
      </Routes>,
      { route: '/surveys/round-1' },
    )

    expect(
      await screen.findByText(/Ответы используются для расчёта признака «удовлетворённость». Опрос не анонимный/),
    ).toBeInTheDocument()
    // До первого прохождения видно предупреждение, что ответы не анонимны.
    expect(screen.getAllByText(/не анонимный/).length).toBeGreaterThan(0)

    const first = screen.getByRole('radiogroup', { name: 'Мне комфортна моя рабочая нагрузка' })
    const second = screen.getByRole('radiogroup', { name: 'Я чувствую поддержку руководителя' })
    fireEvent.click(within(first).getByRole('radio', { name: '4' }))
    fireEvent.click(within(second).getByRole('radio', { name: '5' }))

    const submit = screen.getByRole('button', { name: 'Отправить' })
    expect(submit).toBeEnabled()
    fireEvent.click(submit)

    expect(await screen.findByText('Спасибо, ответ отправлен')).toBeInTheDocument()
    expect(payload).toEqual({
      draft: false,
      answers: [
        { questionId: 'q1', value: 4 },
        { questionId: 'q2', value: 5 },
      ],
    })
  })

  it('объясняет повторную отправку (409 ALREADY_ANSWERED), а не показывает ошибку сервера', async () => {
    server.use(
      http.get('/api/v1/surveys/current', () => HttpResponse.json(surveyRound)),
      http.post('/api/v1/surveys/round-1/answers', () =>
        problem(409, 'ALREADY_ANSWERED', 'Ответ в этом раунде уже отправлен'),
      ),
    )
    mockMe(employeeMe)

    renderWithAuth(
      <Routes>
        <Route path="/surveys/:roundId" element={<SurveyFillPage />} />
      </Routes>,
      { route: '/surveys/round-1' },
    )

    const first = await screen.findByRole('radiogroup', { name: 'Мне комфортна моя рабочая нагрузка' })
    fireEvent.click(within(first).getByRole('radio', { name: '3' }))
    const second = screen.getByRole('radiogroup', { name: 'Я чувствую поддержку руководителя' })
    fireEvent.click(within(second).getByRole('radio', { name: '3' }))

    fireEvent.click(screen.getByRole('button', { name: 'Отправить' }))

    expect(
      await screen.findByText(/Вы уже отправили ответ в этом раунде. Изменить его нельзя/),
    ).toBeInTheDocument()
    expect(screen.queryByText('Ответ в этом раунде уже отправлен')).not.toBeInTheDocument()
  })

  it('HR видит агрегаты и пояснение по скрытым группам', async () => {
    const results: SurveyResultsDto = {
      roundId: 'round-1',
      opensAt: '2026-11-24T09:00:00Z',
      groupBy: 'org',
      minGroupSize: 5,
      groups: [
        {
          id: 'all',
          name: 'Вся организация',
          respondents: 12,
          invited: 20,
          responseRate: 0.6,
          averageIndex: 3.8,
          questions: [{ questionId: 'q1', text: 'Мне комфортна нагрузка', average: 3.5 }],
          dynamics: [{ roundId: 'round-1', opensAt: '2026-11-24T09:00:00Z', averageIndex: 3.8 }],
        },
      ],
      hidden: [{ name: 'Группа поддержки', reason: 'Ответивших 3 — меньше порога 5' }],
    }
    server.use(
      http.get('/api/v1/surveys/current', () => HttpResponse.json({ round: null, answered: false, draft: false, answers: [] })),
      http.get('/api/v1/surveys/results', () => HttpResponse.json(results)),
    )
    mockMe(systemHrMe)

    renderWithAuth(<SurveysPage />, { route: '/surveys?tab=results' })

    expect(await screen.findByText('Вся организация')).toBeInTheDocument()
    expect(screen.getAllByText(/12 из 20/).length).toBeGreaterThan(0)
    expect(screen.getAllByText('3,80').length).toBeGreaterThan(0)
    expect(screen.getByText(/Скрыто групп: 1/)).toBeInTheDocument()
    expect(screen.getByText(/Ответивших 3 — меньше порога 5/)).toBeInTheDocument()
  })

  it('руководителю при малой группе показывает «Агрегат скрыт», а не ошибку', async () => {
    const managerWithResults: MeResponse = {
      ...managerMe,
      permissions: [...managerMe.permissions, { code: 'survey.results.read', scope: 'TEAM' }],
    }
    server.use(
      http.get('/api/v1/surveys/current', () => HttpResponse.json({ round: null, answered: false, draft: false, answers: [] })),
      http.get('/api/v1/surveys/results', () =>
        problem(403, 'ACCESS_DENIED', 'Ответивших 3 — меньше порога 5'),
      ),
    )
    mockMe(managerWithResults)

    renderWithAuth(<SurveysPage />, { route: '/surveys?tab=results' })

    expect(await screen.findByText('Агрегат скрыт')).toBeInTheDocument()
    expect(screen.getByText('Ответивших 3 — меньше порога 5')).toBeInTheDocument()
    expect(screen.queryByText('Не удалось загрузить результаты')).not.toBeInTheDocument()
  })
})

describe('Настройки организации (UX-HR-8)', () => {
  function mockBasics(): void {
    server.use(
      http.get('/api/v1/settings', () => HttpResponse.json(settingsResponse)),
      http.get('/api/v1/org', () =>
        HttpResponse.json({
          name: 'Тенгир Групп',
          currency: 'KGS',
          timezone: 'Asia/Bishkek',
          workDaysMask: 62,
          workHoursPerDay: 8,
        }),
      ),
      http.get('/api/v1/calendar/holidays', () => HttpResponse.json([])),
    )
  }

  it('не сохраняет низкий порог, если он больше высокого, и показывает текст ошибки', async () => {
    mockBasics()
    const put = vi.fn()
    server.use(
      http.put('/api/v1/settings/:key', () => {
        put()
        return HttpResponse.json(settingsResponse)
      }),
    )
    mockMe(systemHrMe)

    renderWithAuth(<SettingsPage />, { route: '/system/settings' })

    const input = await screen.findByLabelText('Низкий порог')
    fireEvent.change(input, { target: { value: '80' } })
    const row = input.closest('div')?.parentElement as HTMLElement
    fireEvent.click(within(row).getByRole('button', { name: 'Сохранить' }))

    expect(await screen.findByText('Низкий порог должен быть меньше высокого.')).toBeInTheDocument()
    expect(put).not.toHaveBeenCalled()
  })

  it('сохраняет порог через PUT /settings/{key} и предлагает пересчёт снимков', async () => {
    mockBasics()
    const captured: { key?: string; body?: unknown } = {}
    const recalc = vi.fn()
    server.use(
      http.put('/api/v1/settings/:key', async ({ request, params }) => {
        captured.key = String(params.key)
        captured.body = await request.json()
        return HttpResponse.json({
          ...settingsResponse,
          values: { ...settingsResponse.values, 'risk.highThreshold': 70 },
          risk: { ...settingsResponse.risk, highThreshold: 70 },
        })
      }),
      http.post('/api/v1/risk/recalculate', () => {
        recalc()
        return HttpResponse.json({ jobId: 'job-1' })
      }),
      http.get('/api/v1/risk/jobs/job-1', () =>
        HttpResponse.json({
          id: 'job-1',
          status: 'RUNNING',
          total: 100,
          processed: 10,
          failed: 0,
          createdAt: '2026-11-25T10:00:00Z',
        }),
      ),
    )
    mockMe(systemHrMe)

    renderWithAuth(<SettingsPage />, { route: '/system/settings' })

    const input = await screen.findByLabelText('Высокий порог')
    fireEvent.change(input, { target: { value: '70' } })
    const row = input.closest('div')?.parentElement as HTMLElement
    fireEvent.click(within(row).getByRole('button', { name: 'Сохранить' }))

    expect(await screen.findByText('Высокий порог: сохранено')).toBeInTheDocument()
    expect(captured.key).toBe('risk.highThreshold')
    expect(captured.body).toEqual({ value: 70 })
    await waitFor(() => expect(recalc).toHaveBeenCalledTimes(1))
    expect(await screen.findByText(/Пересчёт: Выполняется · 10 из 100/)).toBeInTheDocument()
  })
})

describe('Модель (UX-HR-8m, S4)', () => {
  const cards: ModelCard[] = [
    {
      algorithm: 'LOGREG',
      version: '2026.11.30-1',
      trainedAt: '2026-11-30T12:19:17Z',
      dataOrigin: 'SYNTHETIC',
      calibrated: false,
      metrics: { roc_auc: 0.693, pr_auc: 0.317, brier: 0.121, ece: 0.011, recall_at_top20: 0.365 },
      descriptionRu: 'Логистическая регрессия: простая и интерпретируемая модель.',
      active: true,
    },
    {
      algorithm: 'RANDOM_FOREST',
      version: '2026.11.30-1',
      trainedAt: '2026-11-30T12:20:00Z',
      dataOrigin: 'SYNTHETIC',
      calibrated: true,
      metrics: { roc_auc: 0.701, pr_auc: 0.33 },
      descriptionRu: 'Случайный лес.',
      active: false,
    },
    {
      algorithm: 'GRADIENT_BOOSTING',
      version: '2026.11.30-1',
      trainedAt: '2026-11-30T12:21:00Z',
      dataOrigin: 'SYNTHETIC',
      calibrated: true,
      metrics: { roc_auc: 0.72 },
      descriptionRu: 'Градиентный бустинг.',
      active: false,
    },
    {
      algorithm: 'RULES',
      version: '2026.11.30-1',
      trainedAt: '2026-11-30T12:22:00Z',
      dataOrigin: 'REAL',
      calibrated: false,
      metrics: {},
      descriptionRu: 'Правила без обучения.',
      active: false,
    },
  ]

  it('открывает диалог пересчёта и вызывает PUT /models/active', async () => {
    const captured: unknown[] = []
    server.use(
      http.get('/api/v1/models', () => HttpResponse.json(cards)),
      http.put('/api/v1/models/active', async ({ request }) => {
        captured.push(await request.json())
        return new HttpResponse(null, { status: 204 })
      }),
    )
    mockMe(systemHrMe)

    renderWithAuth(<ModelPage />, { route: '/system/model' })

    const forest = await screen.findByRole('article', { name: 'Алгоритм Случайный лес' })
    fireEvent.click(within(forest).getByRole('button', { name: 'Применить' }))

    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByText('Применить «Случайный лес»?')).toBeInTheDocument()
    const recalcCheckbox = within(dialog).getByRole('checkbox', {
      name: /Применить и пересчитать всех сейчас/,
    })
    expect(recalcCheckbox).toBeChecked()

    fireEvent.click(within(dialog).getByRole('button', { name: 'Применить' }))

    expect(await screen.findByText(/Алгоритм применён, пересчёт всех сотрудников запущен/)).toBeInTheDocument()
    expect(captured[0]).toEqual({ algorithm: 'RANDOM_FOREST', recalculate: true })
  })

  it('показывает плашку, если ML-сервис не отдал метрики', async () => {
    server.use(
      http.get('/api/v1/models', () =>
        HttpResponse.json(cards.map((card) => ({ ...card, metrics: {}, version: null, trainedAt: null }))),
      ),
    )
    mockMe(systemHrMe)

    renderWithAuth(<ModelPage />, { route: '/system/model' })

    expect(await screen.findByText('Метрики недоступны: ML-сервис не отвечает')).toBeInTheDocument()
    // «Правила без обучения» — отдельный текст: у детерминированного алгоритма метрик качества нет.
    expect(screen.getAllByText('Метрики недоступны: ML-сервис не отвечает.').length).toBe(3)
  })
})

describe('Импорт CSV (UX-HR-6, S5)', () => {
  it('показывает пробный прогон с ошибками и загружает файл', async () => {
    let imported = false
    server.use(
      http.get('/api/v1/imports', () => HttpResponse.json({ items: [], page: 0, size: 25, total: 0 })),
      http.post('/api/v1/imports/employees/dry-run', () =>
        HttpResponse.json({
          total: 4,
          created: 2,
          updated: 1,
          skipped: 1,
          errors: [{ row: 3, column: 'e-mail', message: 'Некорректный e-mail' }],
        }),
      ),
      http.post('/api/v1/imports/employees', () => {
        imported = true
        return HttpResponse.json({
          id: 'job-1',
          entity: 'employees',
          fileName: 'employees.csv',
          status: 'QUEUED',
          total: 4,
          createdCount: 0,
          updatedCount: 0,
          skippedCount: 0,
          errorCount: 0,
          createdAt: '2026-12-01T09:00:00Z',
        })
      }),
      http.get('/api/v1/imports/job-1', () =>
        HttpResponse.json({
          id: 'job-1',
          entity: 'employees',
          fileName: 'employees.csv',
          status: 'DONE',
          total: 4,
          createdCount: 2,
          updatedCount: 1,
          skippedCount: 1,
          errorCount: 1,
          createdAt: '2026-12-01T09:00:00Z',
          finishedAt: '2026-12-01T09:01:00Z',
        }),
      ),
    )
    mockMe(systemHrMe)

    renderWithAuth(<ImportPage />, { route: '/system/import' })

    const file = new File(['e-mail,full_name\n'], 'employees.csv', { type: 'text/csv' })
    const input = await screen.findByLabelText('Файл CSV для импорта')
    fireEvent.change(input, { target: { files: [file] } })

    expect(await screen.findByText('Будет создано')).toBeInTheDocument()
    expect(screen.getByText('Некорректный e-mail')).toBeInTheDocument()
    expect(screen.getByText('e-mail')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Загрузить' }))

    expect(await screen.findByText('Импорт завершён')).toBeInTheDocument()
    expect(imported).toBe(true)
    expect(screen.getByRole('button', { name: 'Скачать ошибки' })).toBeInTheDocument()
    expect(screen.getByText(/Создано/)).toBeInTheDocument()
  })

  it('объясняет IMPORT_TOO_LARGE понятным текстом', async () => {
    server.use(
      http.get('/api/v1/imports', () => HttpResponse.json({ items: [], page: 0, size: 25, total: 0 })),
      http.post('/api/v1/imports/employees/dry-run', () =>
        problem(400, 'IMPORT_TOO_LARGE', 'Файл больше 10 МБ'),
      ),
    )
    mockMe(systemHrMe)

    renderWithAuth(<ImportPage />, { route: '/system/import' })

    const file = new File(['x'], 'big.csv', { type: 'text/csv' })
    fireEvent.change(await screen.findByLabelText('Файл CSV для импорта'), { target: { files: [file] } })

    expect(
      await screen.findByText(/Файл больше 10 МБ или в нём больше 50 000 строк/),
    ).toBeInTheDocument()
  })
})

describe('Журнал аудита (UX-HR-10)', () => {
  it('читает фильтры из URL и передаёт их на сервер', async () => {
    const captured = { url: undefined as URL | undefined }
    server.use(
      http.get('/api/v1/users', () => HttpResponse.json([])),
      http.get('/api/v1/audit', ({ request }) => {
        captured.url = new URL(request.url)
        return HttpResponse.json({
          items: [
            {
              id: 'audit-1',
              at: '2026-11-30T10:15:00Z',
              actorId: 'user-hr',
              actorName: 'Айгуль Осмонова',
              eventType: 'SETTINGS_CHANGED',
              objectType: 'settings',
              objectId: 'risk.lowThreshold',
              details: { key: 'risk.lowThreshold', old: '33', new: '40' },
              ip: '10.0.0.5',
            },
          ],
          page: 1,
          size: 25,
          total: 26,
        })
      }),
    )
    mockMe(systemHrMe)

    renderWithAuth(<AuditPage />, {
      route: '/system/audit?eventType=SETTINGS_CHANGED&objectType=settings&page=1',
    })

    const table = await screen.findByRole('table', { name: 'Журнал аудита' })
    expect(within(table).getByText('Изменение настроек')).toBeInTheDocument()
    expect(within(table).getByText('Айгуль Осмонова')).toBeInTheDocument()
    expect(within(table).getByText('Детали (3)')).toBeInTheDocument()
    expect(screen.getByLabelText('Фильтр по событию')).toHaveValue('SETTINGS_CHANGED')
    expect(screen.getByLabelText('Фильтр по объекту')).toHaveValue('settings')
    expect(captured.url?.searchParams.get('eventType')).toBe('SETTINGS_CHANGED')
    expect(captured.url?.searchParams.get('objectType')).toBe('settings')
    expect(captured.url?.searchParams.get('page')).toBe('1')
    expect(screen.queryByText('SETTINGS_CHANGED')).not.toBeInTheDocument()
  })
})

describe('Мои данные и поощрения (UX-ST-6, UX-ST-7)', () => {
  it('не показывает сотруднику его риск и не запрашивает риск-эндпоинты', async () => {
    const riskRequests = vi.fn()
    server.use(
      http.get('/api/v1/risk', () => {
        riskRequests()
        return HttpResponse.json({})
      }),
      http.get('/api/v1/risk/:id', () => {
        riskRequests()
        return HttpResponse.json({})
      }),
    )
    mockMe(employeeMe)

    renderWithAuth(<MyDataPage />, { route: '/me/data' })

    expect(await screen.findByRole('heading', { name: 'Мои данные и как они используются' })).toBeInTheDocument()
    expect(screen.getByText(/Оценка не используется для наказания, понижения, увольнения/)).toBeInTheDocument()
    expect(screen.getByText('Нагрузка')).toBeInTheDocument()
    expect(screen.getByText('Пропущенные 1:1')).toBeInTheDocument()
    // Балл и уровень по сотруднику не отдаются и не рисуются.
    expect(screen.queryByText('Высокий')).not.toBeInTheDocument()
    expect(screen.queryByText('Средний')).not.toBeInTheDocument()
    expect(screen.queryByText(/балл риска/i)).not.toBeInTheDocument()
    expect(riskRequests).not.toHaveBeenCalled()
  })

  it('показывает только свои утверждённые и выплаченные премии', async () => {
    server.use(
      http.get('/api/v1/actions', () =>
        HttpResponse.json({
          items: [
            {
              id: 'a-1',
              employeeId: 'emp-1',
              employeeName: 'Нурлан Ким',
              type: 'BONUS',
              title: 'Премия за проект «Атлас»',
              description: 'Закрыл релиз',
              status: 'APPROVED',
              rewardLevel: 'M',
              amount: '15000.00',
              currency: 'KGS',
              createdAt: '2026-11-20T10:00:00Z',
              decidedAt: '2026-11-21T10:00:00Z',
            },
            {
              id: 'a-2',
              employeeId: 'emp-1',
              type: 'BONUS',
              title: 'Черновик премии',
              description: 'Ещё не утверждено',
              status: 'PROPOSED',
              rewardLevel: 'S',
              amount: '5000.00',
              currency: 'KGS',
              createdAt: '2026-11-22T10:00:00Z',
            },
            {
              id: 'a-3',
              employeeId: 'emp-1',
              type: 'RETENTION_MEASURE',
              title: 'Разговор о перспективах',
              description: 'Плановая встреча',
              status: 'DONE',
              createdAt: '2026-11-10T10:00:00Z',
            },
            {
              id: 'a-4',
              employeeId: 'emp-2',
              type: 'BONUS',
              title: 'Чужая премия',
              description: 'Другой сотрудник',
              status: 'DONE',
              rewardLevel: 'L',
              amount: '30000.00',
              currency: 'KGS',
              createdAt: '2026-11-10T10:00:00Z',
            },
          ],
          page: 0,
          size: 100,
          total: 4,
        }),
      ),
    )
    mockMe(employeeMe)

    renderWithAuth(<MyRewardsPage />, { route: '/me/rewards' })

    expect(await screen.findByText('Премия за проект «Атлас»')).toBeInTheDocument()
    const row = screen.getByText('Премия за проект «Атлас»').closest('tr') as HTMLElement
    expect(within(row).getByText('15 000 KGS')).toBeInTheDocument()
    expect(screen.queryByText('Черновик премии')).not.toBeInTheDocument()
    expect(screen.queryByText('Разговор о перспективах')).not.toBeInTheDocument()
    expect(screen.queryByText('Чужая премия')).not.toBeInTheDocument()
    expect(screen.queryByText('Основание')).not.toBeInTheDocument()
  })
})

describe('Встречи 1:1 (UX-MG-3)', () => {
  it('показывает пропущенную встречу и отменяет запланированную с комментарием', async () => {
    let cancelBody: unknown = null
    server.use(
      http.get('/api/v1/employees', () => HttpResponse.json({ items: [], page: 0, size: 100, total: 0 })),
      http.get('/api/v1/one-on-ones', () =>
        HttpResponse.json([
          {
            id: 'm-1',
            employeeId: 'emp-1',
            employeeName: 'Иван Петров',
            organizerId: 'emp-hr',
            organizerName: 'Айгуль Осмонова',
            scheduledAt: '2026-12-05T10:00:00Z',
            topic: 'Планы на квартал',
            status: 'PLANNED',
          },
          {
            id: 'm-2',
            employeeId: 'emp-2',
            employeeName: 'Мария Ли',
            organizerId: 'emp-hr',
            organizerName: 'Айгуль Осмонова',
            scheduledAt: '2026-11-01T10:00:00Z',
            topic: 'Разбор нагрузки',
            status: 'MISSED',
          },
        ]),
      ),
      http.post('/api/v1/one-on-ones/m-1/cancel', async ({ request }) => {
        cancelBody = await request.json()
        return HttpResponse.json({
          id: 'm-1',
          employeeId: 'emp-1',
          organizerId: 'emp-hr',
          scheduledAt: '2026-12-05T10:00:00Z',
          topic: 'Планы на квартал',
          status: 'CANCELLED',
        })
      }),
    )
    mockMe(systemHrMe)

    renderWithAuth(<OneOnOnesPage />, { route: '/one-on-ones' })

    expect(await screen.findByText('Иван Петров')).toBeInTheDocument()
    expect(screen.getByText('Пропущена')).toBeInTheDocument()
    expect(screen.getByText('Мария Ли')).toBeInTheDocument()

    const row = screen.getByText('Иван Петров').closest('tr') as HTMLElement
    fireEvent.click(within(row).getByRole('button', { name: 'Отменить' }))

    const dialog = await screen.findByRole('dialog')
    fireEvent.change(within(dialog).getByLabelText(/Комментарий/), {
      target: { value: 'Сотрудник в командировке' },
    })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Отменить встречу' }))

    await waitFor(() => expect(cancelBody).toEqual({ comment: 'Сотрудник в командировке' }))
  })
})
