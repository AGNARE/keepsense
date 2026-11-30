import { describe, expect, it } from 'vitest'
import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { QueuePage } from '@/features/queue/QueuePage'
import { renderWithAuth, mockMe } from '@/test/utils'
import { employeeMe, hrMe, server } from '@/test/server'
import type { HomeQueueResponse } from '@/api/types'

const hrQueue: HomeQueueResponse = {
  role: 'HR',
  blocks: [
    {
      id: 'to-decide',
      title: 'Требуют решения',
      hint: 'Сотрудники с высоким уровнем внимания без активного действия.',
      count: 1,
      allTo: '/risk?level=HIGH',
      items: [
        {
          kind: 'employee',
          title: 'Иван Петров',
          subtitle: 'Нагрузка и переработки',
          to: '/people/emp-1',
          badge: { label: 'Высокий', tone: 'danger' },
          meta: '72 балла',
        },
      ],
    },
  ],
  kpis: [{ label: 'Высокий уровень сейчас', value: '4', hint: 'из 38 сотрудников' }],
}

const employeeQueue: HomeQueueResponse = {
  role: 'EMPLOYEE',
  blocks: [
    {
      id: 'tasks',
      title: 'Мои задачи',
      count: 1,
      allTo: '/me/tasks',
      items: [{ kind: 'task', title: 'Подготовить отчёт', subtitle: 'Проект «Атлас»', to: '/projects/p1/tasks/t1' }],
    },
  ],
}

describe('«Моя очередь» по ролям', () => {
  it('HR видит блок «Требуют решения» со ссылкой на сотрудника', async () => {
    mockMe(hrMe)
    server.use(http.get('/api/v1/home/queue', () => HttpResponse.json(hrQueue)))

    const { container } = renderWithAuth(<QueuePage />)

    expect(await screen.findByText('Требуют решения')).toBeInTheDocument()
    expect(screen.getByText('Иван Петров')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Иван Петров/ })).toHaveAttribute('href', '/people/emp-1')
    expect(screen.getByText('Высокий уровень сейчас')).toBeInTheDocument()
    expect(container.textContent).not.toContain('to-decide')
  })

  it('сотрудник видит свои задачи и приветствие своей роли', async () => {
    mockMe(employeeMe)
    server.use(http.get('/api/v1/home/queue', () => HttpResponse.json(employeeQueue)))

    renderWithAuth(<QueuePage />)

    expect(await screen.findByText('Мои задачи')).toBeInTheDocument()
    expect(screen.getByText('Подготовить отчёт')).toBeInTheDocument()
    expect(await screen.findByText(/Ваши задачи, часы и опросы/)).toBeInTheDocument()
    expect(screen.queryByText('Требуют решения')).not.toBeInTheDocument()
  })
})
