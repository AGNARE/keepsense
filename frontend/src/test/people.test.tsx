import { describe, expect, it, vi } from 'vitest'
import { fireEvent, screen, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { PeoplePage } from '@/features/people/PeoplePage'
import type { EmployeeDto, PageResponse } from '@/api/types'
import { renderWithAuth, mockMe, problem } from '@/test/utils'
import { managerMe, server } from '@/test/server'

const employees: EmployeeDto[] = [
  {
    id: 'emp-1',
    fullName: 'Иван Петров',
    email: 'ivan@keepsense.kg',
    departmentId: 'dep-1',
    position: 'Аналитик',
    grade: 'MIDDLE',
    managerId: 'emp-mgr',
    managerName: 'Данияр Абдиев',
    hireDate: '2024-02-01',
    status: 'ACTIVE',
    tenureMonths: 21,
  },
  {
    id: 'emp-2',
    fullName: 'Мария Ли',
    email: 'maria@keepsense.kg',
    departmentId: 'dep-1',
    position: 'Дизайнер',
    grade: 'SENIOR',
    status: 'ON_LEAVE',
    tenureMonths: 40,
  },
]

const page: PageResponse<EmployeeDto> = { items: employees, page: 0, size: 25, total: 2 }

function mockDictionaries(): void {
  server.use(
    http.get('/api/v1/departments', () => HttpResponse.json([{ id: 'dep-1', name: 'Аналитика', parentId: null }])),
  )
}

describe('/people', () => {
  it('показывает загрузку, затем данные без колонки оклада у руководителя', async () => {
    mockMe(managerMe)
    mockDictionaries()
    server.use(http.get('/api/v1/employees', () => HttpResponse.json(page)))

    renderWithAuth(<PeoplePage />, { route: '/people' })

    expect(await screen.findByText('Иван Петров')).toBeInTheDocument()
    expect(screen.getByText('Мария Ли')).toBeInTheDocument()
    expect(screen.getByRole('columnheader', { name: /Сотрудник/ })).toBeInTheDocument()
    expect(screen.queryByRole('columnheader', { name: 'Оклад' })).not.toBeInTheDocument()

    // Коды перечислений не попадают в разметку — только русские подписи.
    const table = within(screen.getByRole('table', { name: 'Список сотрудников' }))
    expect(table.getByText('В отпуске')).toBeInTheDocument()
    expect(table.getByText('Старший')).toBeInTheDocument()
    expect(table.queryByText('ON_LEAVE')).not.toBeInTheDocument()
    expect(table.queryByText('SENIOR')).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Иван Петров' })).toHaveAttribute('href', '/people/emp-1')
  })

  it('читает фильтры и страницу из URL и передаёт их на сервер', async () => {
    mockMe(managerMe)
    mockDictionaries()
    const captured: { url?: URL } = {}
    server.use(
      http.get('/api/v1/employees', ({ request }) => {
        captured.url = new URL(request.url)
        return HttpResponse.json(page)
      }),
    )

    renderWithAuth(<PeoplePage />, { route: '/people?grade=SENIOR&status=ON_LEAVE&page=2&density=compact' })

    expect(await screen.findByText('Иван Петров')).toBeInTheDocument()
    expect(captured.url?.searchParams.get('grade')).toBe('SENIOR')
    expect(captured.url?.searchParams.get('status')).toBe('ON_LEAVE')
    expect(captured.url?.searchParams.get('page')).toBe('2')
    expect(screen.getByLabelText('Фильтр по грейду')).toHaveValue('SENIOR')
    expect(screen.getByLabelText('Фильтр по статусу')).toHaveValue('ON_LEAVE')
  })

  it('показывает пустое состояние, когда сотрудников нет', async () => {
    mockMe(managerMe)
    mockDictionaries()
    server.use(http.get('/api/v1/employees', () => HttpResponse.json({ items: [], page: 0, size: 25, total: 0 })))

    renderWithAuth(<PeoplePage />, { route: '/people' })

    expect(await screen.findByText('Пока нет сотрудников')).toBeInTheDocument()
  })

  it('показывает ошибку сервера и повторяет запрос по кнопке', async () => {
    mockMe(managerMe)
    mockDictionaries()
    const handler = vi
      .fn()
      .mockImplementationOnce(() => problem(500, 'INTERNAL_ERROR', 'Сервис временно недоступен'))
      .mockImplementation(() => HttpResponse.json(page))
    server.use(http.get('/api/v1/employees', handler))

    renderWithAuth(<PeoplePage />, { route: '/people' })

    expect(await screen.findByText('Не удалось загрузить список сотрудников')).toBeInTheDocument()
    expect(screen.getByText('Сервис временно недоступен')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Повторить' }))

    expect(await screen.findByText('Иван Петров')).toBeInTheDocument()
    expect(handler).toHaveBeenCalledTimes(2)
  })
})
