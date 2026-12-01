import { describe, expect, it } from 'vitest'
import type { ReactNode } from 'react'
import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { Route, Routes } from 'react-router-dom'
import { http, HttpResponse } from 'msw'
import { ActionsPage } from '@/features/actions/ActionsPage'
import { ActionDetailPage } from '@/features/actions/ActionDetailPage'
import { ActionNewPage } from '@/features/actions/ActionNewPage'
import type { EmployeeDto, HrActionDto, MeResponse } from '@/api/types'
import { mockMe, problem, renderWithAuth } from '@/test/utils'
import { hrMe, managerMe, server } from '@/test/server'

const employee: EmployeeDto = {
  id: 'emp-1',
  fullName: 'Иван Петров',
  email: 'ivan@keepsense.kg',
  departmentId: 'dep-1',
  departmentName: 'Аналитика',
  position: 'Аналитик',
  grade: 'MIDDLE',
  managerId: 'emp-mgr',
  managerName: 'Данияр Абдиев',
  hireDate: '2024-02-01',
  status: 'ACTIVE',
  tenureMonths: 21,
}

const action: HrActionDto = {
  id: 'act-1',
  employeeId: 'emp-1',
  employeeName: 'Иван Петров',
  type: 'BONUS',
  title: 'Поощрение: Иван Петров',
  description: 'Основание: высокий результат и риск удержания. Обсудили с руководителем.',
  proposedBy: 'user-mgr',
  proposedByName: 'Данияр Абдиев',
  responsibleId: 'emp-mgr',
  responsibleName: 'Данияр Абдиев',
  dueDate: '2026-12-15',
  rewardLevel: 'M',
  amount: '15000.00',
  currency: 'KGS',
  status: 'PROPOSED',
  overBudget: false,
  selfApproved: false,
  basis: {
    riskScore: 78,
    riskLevel: 'HIGH',
    coverage: 6,
    algorithm: 'LOGREG',
    computedAt: '2026-11-29T02:00:00Z',
    kpi: 82,
  },
  budgetId: 'budget-1',
  createdAt: '2026-11-30T09:00:00Z',
  updatedAt: '2026-11-30T09:00:00Z',
  overdue: false,
}

const approverMe: MeResponse = {
  ...hrMe,
  permissions: [
    ...hrMe.permissions,
    { code: 'action.approve', scope: 'ALL' },
    { code: 'action.execute', scope: 'ALL' },
    { code: 'budget.read', scope: 'ALL' },
    { code: 'budget.manage', scope: 'ALL' },
  ],
}

function mockDictionaries(): void {
  server.use(
    http.get('/api/v1/departments', () => HttpResponse.json([{ id: 'dep-1', name: 'Аналитика' }])),
    http.get('/api/v1/employees', () =>
      HttpResponse.json({ items: [employee], page: 0, size: 100, total: 1 }),
    ),
    http.get('/api/v1/notifications', () => HttpResponse.json([])),
    http.get('/api/v1/csrf', () => HttpResponse.json({ token: 'test-token' })),
  )
}

function renderAt(path: string, element: ReactNode, route: string) {
  return renderWithAuth(
    <Routes>
      <Route path={path} element={element} />
    </Routes>,
    { route },
  )
}

describe('/actions — список действий', () => {
  it('показывает «Раздел в разработке», если сервер отвечает 404', async () => {
    mockMe(hrMe)
    mockDictionaries()
    server.use(
      http.get('/api/v1/actions', () => problem(404, 'NOT_FOUND', 'Не найдено')),
      http.get('/api/v1/budgets', () => HttpResponse.json([])),
    )

    renderWithAuth(<ActionsPage />, { route: '/actions' })

    expect(await screen.findByText('Раздел в разработке')).toBeInTheDocument()
  })

  it('передаёт вкладку и фильтры на сервер, у руководителя нет колонки суммы', async () => {
    mockMe(managerMe)
    mockDictionaries()
    const captured: { url?: URL } = {}
    server.use(
      http.get('/api/v1/actions', ({ request }) => {
        captured.url = new URL(request.url)
        return HttpResponse.json({ items: [action], page: 0, size: 25, total: 1 })
      }),
    )

    renderWithAuth(<ActionsPage />, { route: '/actions?tab=proposed&type=BONUS&mine=1' })

    expect(await screen.findByText('Поощрение: Иван Петров')).toBeInTheDocument()
    expect(captured.url?.searchParams.get('tab')).toBe('proposed')
    expect(captured.url?.searchParams.get('type')).toBe('BONUS')
    expect(captured.url?.searchParams.get('mine')).toBe('true')
    expect(screen.queryByRole('columnheader', { name: 'Сумма' })).not.toBeInTheDocument()
    const table = screen.getByRole('table', { name: 'Список действий' })
    expect(within(table).getByText('На согласовании')).toBeInTheDocument()
    expect(screen.queryByText('PROPOSED')).not.toBeInTheDocument()
  })
})

describe('/actions/new — предложение действия', () => {
  function mockFormContext(): void {
    mockDictionaries()
    server.use(
      http.get('/api/v1/employees/emp-1', () => HttpResponse.json(employee)),
      http.get('/api/v1/employees/emp-1/recommendation', () =>
        HttpResponse.json({
          employeeId: 'emp-1',
          segment: 'REWARD',
          title: 'Поощрить',
          text: 'Высокий результат при среднем уровне внимания — стоит рассмотреть поощрение.',
          suggestedActions: ['Поощрение'],
          suggestedRewardLevel: 'M',
          kpi: 82,
          riskScore: 40,
          riskLevel: 'MEDIUM',
          computedAt: '2026-11-29T02:00:00Z',
        }),
      ),
      http.get('/api/v1/action-types', () =>
        HttpResponse.json([{ id: 'type-1', code: 'ONE_ON_ONE', title: 'Разговор 1:1 о перспективах', active: true, sort: 1 }]),
      ),
      http.get('/api/v1/risk/emp-1', () => problem(404, 'NOT_FOUND', 'Снимок не рассчитан')),
    )
  }

  it('у руководителя нет поля суммы — только уровень', async () => {
    mockMe(managerMe)
    mockFormContext()

    renderWithAuth(<ActionNewPage />, { route: '/actions/new?employee=emp-1' })

    expect(await screen.findByLabelText(/Обоснование/)).toBeInTheDocument()
    expect(await screen.findByText('Уровень поощрения')).toBeInTheDocument()
    expect(screen.queryByLabelText('Расчётная сумма')).not.toBeInTheDocument()
    expect(screen.getByText(/Руководитель выбирает уровень, сумму рассчитывает сервер/)).toBeInTheDocument()
  })

  it('валидирует обоснование не короче 10 символов и не отправляет форму', async () => {
    mockMe(managerMe)
    mockFormContext()
    let posted = 0
    server.use(
      http.post('/api/v1/actions', () => {
        posted += 1
        return HttpResponse.json({ action, events: [] }, { status: 201 })
      }),
    )

    renderWithAuth(<ActionNewPage />, { route: '/actions/new?employee=emp-1' })

    const description = await screen.findByLabelText(/Обоснование/)
    await screen.findByText('Уровень поощрения')
    fireEvent.change(description, { target: { value: 'коротко' } })
    fireEvent.click(screen.getByRole('button', { name: 'Отправить на согласование' }))

    expect(await screen.findByText('Обоснование — не короче 10 символов')).toBeInTheDocument()
    expect(posted).toBe(0)
  })

  it('для HR показывает расчётную сумму только для чтения', async () => {
    mockMe(hrMe)
    mockFormContext()

    renderWithAuth(<ActionNewPage />, { route: '/actions/new?employee=emp-1' })

    const amount = await screen.findByLabelText('Расчётная сумма')
    expect(amount).toHaveAttribute('readonly')
    expect(amount).toHaveValue('Рассчитает сервер')
  })
})

describe('/actions/:id — карточка действия', () => {
  function mockDetail(me: MeResponse, overrides: Partial<HrActionDto> = {}): void {
    mockMe(me)
    mockDictionaries()
    server.use(
      http.get('/api/v1/actions/act-1', () =>
        HttpResponse.json({ action: { ...action, ...overrides }, events: [] }),
      ),
      http.get('/api/v1/budgets', () =>
        HttpResponse.json([
          {
            id: 'budget-1',
            departmentId: null,
            departmentName: null,
            periodStart: '2026-11-01',
            periodEnd: '2026-11-30',
            limit: '100000.00',
            reserved: '95000.00',
            spent: '0.00',
            remaining: '5000.00',
            currency: 'KGS',
            overBudget: false,
          },
        ]),
      ),
    )
  }

  it('при BUDGET_EXCEEDED показывает ссылку на бюджет и диалог владельца', async () => {
    mockDetail(approverMe)
    server.use(
      http.post('/api/v1/actions/act-1/approve', () =>
        problem(409, 'BUDGET_EXCEEDED', 'Недостаточно бюджета: остаток 5000.00, требуется 15000.00'),
      ),
    )

    renderAt('/actions/:id', <ActionDetailPage />, '/actions/act-1')

    fireEvent.click(await screen.findByRole('button', { name: 'Утвердить' }))
    const dialog = await screen.findByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: 'Утвердить' }))

    // Пока диалог открыт, Radix скрывает фон из дерева доступности — проверяем ссылку по тексту.
    const budgetLink = (await screen.findByText('Открыть бюджет')).closest('a')
    expect(budgetLink).toHaveAttribute('href', '/system/budget')
    expect(screen.getAllByText(/Недостаточно бюджета/).length).toBeGreaterThan(0)
    expect(screen.getAllByText('Утвердить сверх бюджета').length).toBeGreaterThan(0)
  })

  it('при SELF_ACTION_FORBIDDEN объясняет, почему нельзя утвердить своё предложение', async () => {
    mockDetail(approverMe, { proposedBy: approverMe.user.id, proposedByName: approverMe.user.fullName })
    server.use(
      http.post('/api/v1/actions/act-1/approve', () =>
        problem(409, 'SELF_ACTION_FORBIDDEN', 'Автор предложения не может утверждать своё действие'),
      ),
    )

    renderAt('/actions/:id', <ActionDetailPage />, '/actions/act-1')

    fireEvent.click(await screen.findByRole('button', { name: 'Утвердить' }))
    const dialog = await screen.findByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: 'Утвердить' }))

    await waitFor(() =>
      expect(screen.getByText(/Своё предложение утверждать нельзя/)).toBeInTheDocument(),
    )
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })
})
