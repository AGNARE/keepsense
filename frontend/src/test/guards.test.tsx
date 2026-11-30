import { describe, expect, it } from 'vitest'
import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { Route, Routes, useLocation } from 'react-router-dom'
import { RequireAuth, RequirePermission } from '@/app/guards'
import { renderWithAuth, mockMe, problem } from '@/test/utils'
import { employeeMe, server } from '@/test/server'

function LoginProbe() {
  const location = useLocation()
  return (
    <div>
      Форма входа<span data-testid="search">{location.search}</span>
    </div>
  )
}

describe('guards', () => {
  it('без права показывает «Недостаточно прав» и не запрашивает данные', async () => {
    mockMe(employeeMe)
    let riskRequested = false
    server.use(
      http.get('/api/v1/risk', () => {
        riskRequested = true
        return HttpResponse.json({ items: [], page: 0, size: 25, total: 0 })
      }),
    )

    renderWithAuth(
      <Routes>
        <Route element={<RequirePermission permission="risk.read" />}>
          <Route path="/risk" element={<div>радар рисков</div>} />
        </Route>
      </Routes>,
      { route: '/risk' },
    )

    expect(await screen.findByText('Недостаточно прав для этого раздела')).toBeInTheDocument()
    expect(screen.queryByText('радар рисков')).not.toBeInTheDocument()
    expect(riskRequested).toBe(false)
  })

  it('аутентифицированного с правом пропускает к разделу', async () => {
    mockMe(employeeMe)
    renderWithAuth(
      <Routes>
        <Route element={<RequirePermission permission="task.read" />}>
          <Route path="/me/tasks" element={<div>мои задачи</div>} />
        </Route>
      </Routes>,
      { route: '/me/tasks' },
    )

    expect(await screen.findByText('мои задачи')).toBeInTheDocument()
  })

  it('без сессии уводит на /login и сохраняет адрес возврата', async () => {
    server.use(http.get('/api/v1/me', () => problem(401, 'UNAUTHENTICATED', 'Требуется вход в систему')))

    renderWithAuth(
      <Routes>
        <Route path="/login" element={<LoginProbe />} />
        <Route element={<RequireAuth />}>
          <Route path="/people" element={<div>люди</div>} />
        </Route>
      </Routes>,
      { route: '/people' },
    )

    expect(await screen.findByText('Форма входа')).toBeInTheDocument()
    expect(screen.getByTestId('search')).toHaveTextContent('next=%2Fpeople')
    expect(screen.queryByText('люди')).not.toBeInTheDocument()
  })
})
