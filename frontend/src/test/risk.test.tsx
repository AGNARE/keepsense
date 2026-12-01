import { describe, expect, it } from 'vitest'
import { fireEvent, screen, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { RiskRadarPage } from '@/features/risk/RiskRadarPage'
import { RiskPanel } from '@/features/risk/RiskPanel'
import { RiskSimulatePage } from '@/features/risk/RiskSimulatePage'
import type { RadarRow, RiskView } from '@/api/types'
import { mockMe, renderWithAuth } from '@/test/utils'
import { hrMe, server } from '@/test/server'

const radarRows: RadarRow[] = [
  {
    employeeId: 'emp-1',
    employeeName: 'Иван Петров',
    position: 'Аналитик',
    departmentName: 'Аналитика',
    score: 78,
    level: 'HIGH',
    trend30: 12,
    topFactor: 'overtime_ratio',
    coverage: 6,
    recommendationSegment: 'RETAIN_PRIORITY',
    recommendationText: 'Обсудить перспективы и рассмотреть поощрение',
    hasActiveAction: false,
    source: 'ML',
    computedAt: '2026-11-29T02:00:00Z',
  },
  {
    employeeId: 'emp-2',
    employeeName: 'Мария Ли',
    position: 'Дизайнер',
    departmentName: 'Продукт',
    score: 52,
    level: 'MEDIUM',
    trend30: -4,
    topFactor: 'workload_index',
    coverage: 5,
    recommendationSegment: 'WATCH',
    recommendationText: null,
    hasActiveAction: true,
    source: 'FALLBACK',
    computedAt: '2026-11-29T02:00:00Z',
  },
]

const radar = {
  rows: { items: radarRows, page: 0, size: 25, total: 2 },
  totals: { high: 1, medium: 1, low: 0, none: 0, total: 2, costUnderRisk: '125000.00' },
}

function mockDictionaries(): void {
  server.use(http.get('/api/v1/departments', () => HttpResponse.json([{ id: 'dep-1', name: 'Аналитика' }])))
}

describe('/risk — радар рисков', () => {
  it('показывает строки, тренды, фактор и покрытие без сырых кодов', async () => {
    mockMe(hrMe)
    mockDictionaries()
    server.use(http.get('/api/v1/risk', () => HttpResponse.json(radar)))

    renderWithAuth(<RiskRadarPage />, { route: '/risk' })

    expect(await screen.findByText('Иван Петров')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Иван Петров' })).toHaveAttribute('href', '/people/emp-1?tab=signals')

    const table = screen.getByRole('table', { name: 'Радар рисков' })
    expect(table).toHaveTextContent('Высокий')
    expect(table).toHaveTextContent('Средний')
    expect(table).toHaveTextContent('+12')
    expect(table).toHaveTextContent('−4')
    expect(table).toHaveTextContent('Переработки')
    expect(table).toHaveTextContent('6 из 7')
    expect(table).toHaveTextContent('есть действие')
    expect(table).toHaveTextContent('нет действия')

    // Коды перечислений и признаков не попадают в разметку (UX-8).
    expect(screen.queryByText('HIGH')).not.toBeInTheDocument()
    expect(screen.queryByText('RETAIN_PRIORITY')).not.toBeInTheDocument()
    expect(screen.queryByText('overtime_ratio')).not.toBeInTheDocument()

    // Стоимость под риском — из totals, для роли с salary.read.
    expect(screen.getByText(/125[\s\u00A0]?000/)).toBeInTheDocument()
  })

  it('показывает плашку упрощённого расчёта при source = FALLBACK', async () => {
    mockMe(hrMe)
    mockDictionaries()
    server.use(http.get('/api/v1/risk', () => HttpResponse.json(radar)))

    renderWithAuth(<RiskRadarPage />, { route: '/risk' })

    expect(await screen.findByText('Расчёт выполнен упрощённым способом (ML недоступен)')).toBeInTheDocument()
  })

  it('передаёт мультивыбор уровней, фильтры и сортировку на сервер', async () => {
    mockMe(hrMe)
    mockDictionaries()
    const captured: { url?: URL } = {}
    server.use(
      http.get('/api/v1/risk', ({ request }) => {
        captured.url = new URL(request.url)
        return HttpResponse.json(radar)
      }),
    )

    renderWithAuth(<RiskRadarPage />, {
      route: '/risk?level=HIGH&level=MEDIUM&hasActiveAction=false&departmentId=dep-1&sort=trend&dir=asc',
    })

    expect(await screen.findByText('Иван Петров')).toBeInTheDocument()
    expect(captured.url?.searchParams.getAll('level')).toEqual(['HIGH', 'MEDIUM'])
    expect(captured.url?.searchParams.get('hasActiveAction')).toBe('false')
    expect(captured.url?.searchParams.get('departmentId')).toBe('dep-1')
    expect(captured.url?.searchParams.get('sort')).toBe('trend,asc')
  })

  it('показывает пустое состояние, когда оценок нет', async () => {
    mockMe(hrMe)
    mockDictionaries()
    server.use(
      http.get('/api/v1/risk', () =>
        HttpResponse.json({
          rows: { items: [], page: 0, size: 25, total: 0 },
          totals: { high: 0, medium: 0, low: 0, none: 0, total: 0 },
        }),
      ),
    )

    renderWithAuth(<RiskRadarPage />, { route: '/risk' })

    expect(await screen.findByText('Оценок пока нет')).toBeInTheDocument()
  })
})

describe('карточка риска на вкладке «Сигналы»', () => {
  const snapshot: RiskView = {
    employeeId: 'emp-1',
    snapshotId: 'snap-1',
    computedAt: '2026-11-29T02:00:00Z',
    score: null,
    level: 'NONE',
    features: {
      salary_ratio: 1,
      workload_index: 0.7,
      kpi_score: 60,
      tenure_months: 14,
      satisfaction: 0.5,
      missed_1on1_ratio: 0,
      overtime_ratio: 0,
    },
    measured: {
      salary_ratio: true,
      tenure_months: true,
      workload_index: false,
      kpi_score: false,
      satisfaction: false,
      missed_1on1_ratio: false,
      overtime_ratio: false,
    },
    factors: [],
    coverage: 2,
    algorithm: 'LOGREG',
    modelVersion: '1.2.0',
    dataOrigin: 'SYNTHETIC',
    source: 'ML',
    trigger: 'NIGHTLY',
    trend30: null,
  }

  it('при покрытии ниже порога показывает «Недостаточно данных» и чек-лист', async () => {
    mockMe(hrMe)
    server.use(
      http.get('/api/v1/risk/emp-1', () => HttpResponse.json({ snapshot, history: [] })),
      http.get('/api/v1/employees/emp-1/recommendation', () =>
        HttpResponse.json({
          employeeId: 'emp-1',
          segment: 'DATA_NEEDED',
          title: 'Дополнить данные',
          text: 'Пока данных мало, оценка не рассчитывается. Заполните часы, оценку и опрос.',
          suggestedActions: [],
          suggestedRewardLevel: null,
          kpi: null,
          riskScore: null,
          riskLevel: 'NONE',
          computedAt: '2026-11-29T02:00:00Z',
        }),
      ),
    )

    renderWithAuth(<RiskPanel employeeId="emp-1" />, { route: '/people/emp-1?tab=signals' })

    expect(await screen.findByText('Недостаточно данных')).toBeInTheDocument()
    expect(screen.getByText(/Рассчитано 2 из 7 признаков/)).toBeInTheDocument()
    expect(screen.getByText('Нет оценки')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Импорт CSV' })).toHaveAttribute('href', '/system/import')
    expect(screen.getByRole('link', { name: 'Ввести часы' })).toHaveAttribute('href', '/time')
    expect((await screen.findAllByText('Дополнить данные')).length).toBeGreaterThan(0)
  })
})

describe('/risk/simulate — «что если»', () => {
  const snapshot: RiskView = {
    employeeId: 'emp-1',
    snapshotId: 'snap-1',
    computedAt: '2026-11-29T02:00:00Z',
    score: 72,
    level: 'HIGH',
    features: {
      salary_ratio: 1,
      workload_index: 1.2,
      kpi_score: 68,
      tenure_months: 14,
      satisfaction: 0.4,
      missed_1on1_ratio: 0.2,
      overtime_ratio: 0.3,
    },
    measured: {
      salary_ratio: true,
      workload_index: true,
      kpi_score: true,
      tenure_months: true,
      satisfaction: true,
      missed_1on1_ratio: true,
      overtime_ratio: true,
    },
    factors: [],
    coverage: 7,
    algorithm: 'LOGREG',
    modelVersion: '1.2.0',
    dataOrigin: 'SYNTHETIC',
    source: 'ML',
    trigger: 'MANUAL',
    trend30: 3,
  }

  it('дебаунсит запрос, отменяет предыдущий и подписывает «не прогноз»', async () => {
    mockMe(hrMe)
    let calls = 0
    const bodies: { employeeId: string; features: Record<string, number> }[] = []
    server.use(
      http.get('/api/v1/risk/emp-1', () => HttpResponse.json({ snapshot, history: [] })),
      http.post('/api/v1/risk/simulate', async ({ request }) => {
        calls += 1
        bodies.push((await request.json()) as { employeeId: string; features: Record<string, number> })
        return HttpResponse.json({
          probability: 0.41,
          score: 41,
          level: 'MEDIUM',
          factors: [
            { feature: 'workload_index', value: 0.5, baseline: 1.2, contributionPp: -14.2, direction: 'DOWN' },
          ],
          source: 'ML',
        })
      }),
    )

    renderWithAuth(<RiskSimulatePage />, { route: '/risk/simulate?employee=emp-1' })

    expect(await screen.findByText('Оценка направления, не прогноз')).toBeInTheDocument()

    const slider = screen.getByLabelText('Нагрузка')
    fireEvent.change(slider, { target: { value: '1.0' } })
    fireEvent.change(slider, { target: { value: '0.8' } })
    fireEvent.change(slider, { target: { value: '0.5' } })

    await waitFor(() => expect(calls).toBe(1), { timeout: 3000 })
    // Дебаунс: быстрые изменения не порождают второй запрос.
    await new Promise((resolve) => setTimeout(resolve, 500))
    expect(calls).toBe(1)
    expect(bodies[0]?.features.workload_index).toBeCloseTo(0.5, 5)

    expect(await screen.findByText('41')).toBeInTheDocument()
    expect(screen.getByText('−31')).toBeInTheDocument()
    expect(screen.getAllByText(/не прогноз/i).length).toBeGreaterThan(0)
  })
})
