import { describe, expect, it } from 'vitest'
import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { BudgetPage } from '@/features/budget/BudgetPage'
import { OutcomesPage } from '@/features/outcomes/OutcomesPage'
import type { MeResponse, OutcomeSummaryDto } from '@/api/types'
import { mockMe, renderWithAuth } from '@/test/utils'
import { hrMe, server } from '@/test/server'

const metricsMe: MeResponse = {
  ...hrMe,
  permissions: [...hrMe.permissions, { code: 'metrics.read', scope: 'ALL' }],
}

const budgetViewerMe: MeResponse = {
  ...hrMe,
  permissions: [...hrMe.permissions, { code: 'budget.read', scope: 'ALL' }],
}

const outcomeSummary: OutcomeSummaryDto = {
  periodMonths: 6,
  generatedAt: '2026-11-30T09:00:00Z',
  byType: [
    {
      type: 'BONUS',
      typeTitle: 'Поощрение',
      measureTypeCode: null,
      measureTypeTitle: null,
      total: 10,
      done: 8,
      effective: 5,
      partial: 2,
      notEffective: 1,
      unknown: 0,
      effectiveRate: 0.625,
      avgRiskDelta30: -4.2,
      avgRiskDelta60: -7.1,
      avgRiskDelta90: -11.5,
      overBudget: 1,
      cost: '120000.00',
    },
    {
      type: 'RETENTION_MEASURE',
      typeTitle: 'Мера удержания',
      measureTypeCode: 'ONE_ON_ONE',
      measureTypeTitle: 'Разговор 1:1 о перспективах',
      total: 6,
      done: 5,
      effective: 3,
      partial: 1,
      notEffective: 1,
      unknown: 0,
      effectiveRate: 0.6,
      avgRiskDelta30: -2,
      avgRiskDelta60: null,
      avgRiskDelta90: null,
      overBudget: 0,
      cost: '0.00',
    },
  ],
  costs: {
    limit: '500000.00',
    reserved: '150000.00',
    spent: '120000.00',
    remaining: '230000.00',
    currency: 'KGS',
  },
  comparison: [
    { group: 'WITH_ACTION', title: 'Получили меру или поощрение', size: 16, retention6m: 0.875, retention12m: 0.75 },
    {
      group: 'HIGH_NO_ACTION',
      title: 'Был высокий уровень внимания без действия',
      size: 9,
      retention6m: 0.666,
      retention12m: 0.444,
    },
  ],
  modelQuality: {
    exits: 4,
    exitsWithHigh90d: 3,
    highBeforeExitRate: 0.75,
    actionsWithFollowup: 7,
    avgRiskDelta90: -11.5,
  },
  disclaimer:
    'Корреляция, не причинность: группы различаются исходным уровнем риска, KPI и условиями работы, поэтому разница в удержании не доказывает эффект меры.',
}

describe('/system/budget', () => {
  it('показывает бюджеты с остатками; у HR нет кнопок изменения', async () => {
    mockMe(budgetViewerMe)
    server.use(
      http.get('/api/v1/budgets', () =>
        HttpResponse.json([
          {
            id: 'budget-1',
            departmentId: null,
            departmentName: null,
            periodStart: '2026-11-01',
            periodEnd: '2026-11-30',
            limit: '100000.00',
            reserved: '30000.00',
            spent: '20000.00',
            remaining: '50000.00',
            currency: 'KGS',
            overBudget: false,
          },
        ]),
      ),
      http.get('/api/v1/departments', () => HttpResponse.json([])),
    )

    renderWithAuth(<BudgetPage />, { route: '/system/budget' })

    expect(await screen.findByRole('table', { name: 'Бюджеты мотивации' })).toBeInTheDocument()
    expect(screen.getByText('Вся организация')).toBeInTheDocument()
    expect(screen.getAllByText(/100[\s\u00A0]?000 KGS/).length).toBeGreaterThan(0)
    expect(screen.getAllByText(/50[\s\u00A0]?000 KGS/).length).toBeGreaterThan(0)
    expect(screen.queryByRole('button', { name: 'Изменить' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Задать бюджет' })).not.toBeInTheDocument()
  })
})

describe('/metrics/outcomes', () => {
  it('рисует эффективность, группы с размерами и оговорку о корреляции', async () => {
    mockMe(metricsMe)
    server.use(http.get('/api/v1/outcomes/summary', () => HttpResponse.json(outcomeSummary)))

    renderWithAuth(<OutcomesPage />, { route: '/metrics/outcomes' })

    expect(await screen.findByText('Эффективность по типам')).toBeInTheDocument()
    expect(screen.getAllByText('Мера удержания · Разговор 1:1 о перспективах').length).toBeGreaterThan(0)
    expect(screen.getAllByText(/Корреляция, не причинность/).length).toBeGreaterThan(0)
    expect(screen.getByText('16 человек')).toBeInTheDocument()
    expect(screen.getByText('9 человек')).toBeInTheDocument()
    expect(screen.getAllByText(/63\s*%/).length).toBeGreaterThan(0)
    expect(screen.getByText('Качество модели')).toBeInTheDocument()
    expect(screen.getByText(/500[\s\u00A0]?000 KGS/)).toBeInTheDocument()

    // Коды групп и типов не показываются (UX-8).
    expect(screen.queryByText('WITH_ACTION')).not.toBeInTheDocument()
    expect(screen.queryByText('HIGH_NO_ACTION')).not.toBeInTheDocument()
    expect(screen.queryByText('BONUS')).not.toBeInTheDocument()
  })

  it('передаёт выбранный период из URL на сервер', async () => {
    mockMe(metricsMe)
    const captured: { url?: URL } = {}
    server.use(
      http.get('/api/v1/outcomes/summary', ({ request }) => {
        captured.url = new URL(request.url)
        return HttpResponse.json({ ...outcomeSummary, periodMonths: 12 })
      }),
    )

    renderWithAuth(<OutcomesPage />, { route: '/metrics/outcomes?period=12' })

    expect(await screen.findByText('Эффективность по типам')).toBeInTheDocument()
    expect(captured.url?.searchParams.get('period')).toBe('12')
    expect(screen.getByRole('button', { name: '12 мес.' })).toHaveAttribute('aria-pressed', 'true')
  })
})
