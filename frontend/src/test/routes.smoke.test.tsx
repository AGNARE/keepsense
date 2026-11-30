import { describe, expect, it } from 'vitest'
import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { AppRoutes } from '@/app/router'
import { renderWithAuth, mockMe } from '@/test/utils'
import { hrMe, server } from '@/test/server'

function baseHandlers(): void {
  server.use(
    http.get('/api/v1/notifications', () => HttpResponse.json([])),
    http.get('/api/v1/departments', () => HttpResponse.json([{ id: 'dep-1', name: 'Аналитика', parentId: null }])),
    http.get('/api/v1/org', () =>
      HttpResponse.json({
        name: 'Тенгир Групп',
        currency: 'KGS',
        timezone: 'Asia/Bishkek',
        workDaysMask: 62,
        workHoursPerDay: 8,
      }),
    ),
  )
}

describe('маршруты M2 рендерятся без падения', () => {
  it('/projects: портфель проектов с карточкой', async () => {
    mockMe(hrMe)
    baseHandlers()
    server.use(
      http.get('/api/v1/employees', () =>
        HttpResponse.json({
          items: [
            {
              id: 'emp-1',
              fullName: 'Иван Петров',
              grade: 'MIDDLE',
              status: 'ACTIVE',
              tenureMonths: 12,
            },
          ],
          page: 0,
          size: 100,
          total: 1,
        }),
      ),
      http.get('/api/v1/projects', () =>
        HttpResponse.json({
          items: [
            {
              id: 'proj-1',
              name: 'Атлас',
              description: 'Внутренний портал',
              status: 'ACTIVE',
              ownerName: 'Айгуль Осмонова',
              totalTasks: 4,
              openTasks: 2,
              members: [{ employeeId: 'emp-1', fullName: 'Иван Петров' }],
            },
          ],
          page: 0,
          size: 100,
          total: 1,
        }),
      ),
    )

    renderWithAuth(<AppRoutes />, { route: '/projects' })

    expect(await screen.findByRole('heading', { name: 'Проекты' })).toBeInTheDocument()
    expect(await screen.findByText('Атлас')).toBeInTheDocument()
    expect(screen.getByText('2 открыто из 4')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Новый проект' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'План-график' })).toHaveAttribute('href', '/projects/proj-1/timeline')
  })

  it('/time: недельная сетка часов и пустые отсутствия', async () => {
    mockMe(hrMe)
    baseHandlers()
    server.use(
      http.get('/api/v1/employees', () =>
        HttpResponse.json({ items: [], page: 0, size: 100, total: 0 }),
      ),
      http.get('/api/v1/time-entries', () =>
        HttpResponse.json({
          items: [
            { id: 'te-1', employeeId: 'emp-hr', date: '2026-11-30', hours: 8, source: 'MANUAL' },
          ],
          page: 0,
          size: 100,
          total: 1,
        }),
      ),
      http.get('/api/v1/absences', () =>
        HttpResponse.json({ items: [], page: 0, size: 100, total: 0 }),
      ),
    )

    renderWithAuth(<AppRoutes />, { route: '/time' })

    expect(await screen.findByRole('heading', { name: 'Часы и отсутствия' })).toBeInTheDocument()
    expect(await screen.findByText('Отсутствий нет')).toBeInTheDocument()
    expect(screen.getAllByRole('button', { name: '8 ч' }).length).toBeGreaterThan(0)
    const futureDays = screen.queryAllByText('Ввод — в день работы').length
    expect(screen.getAllByRole('button', { name: '8 ч' }).length + futureDays).toBeGreaterThanOrEqual(7)
    expect(screen.getAllByRole('button', { name: 'Добавить отсутствие' }).length).toBeGreaterThan(0)
  })
})
