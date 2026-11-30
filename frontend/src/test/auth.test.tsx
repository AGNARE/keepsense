import { describe, expect, it } from 'vitest'
import { screen } from '@testing-library/react'
import { Can, useAuth } from '@/app/auth'
import { renderWithAuth, mockMe } from '@/test/utils'
import { managerMe, employeeMe } from '@/test/server'

function Probe() {
  const { has, scopeOf } = useAuth()
  return (
    <div>
      <span data-testid="risk">{has('risk.read') ? 'есть' : 'нет'}</span>
      <span data-testid="scope">{scopeOf('risk.read') ?? '—'}</span>
      <Can permission="risk.read">
        <span>блок риска</span>
      </Can>
      <Can permission="risk.read" scope="ALL">
        <span>риск по всей организации</span>
      </Can>
      <Can permission="salary.read" fallback={<span>оклад скрыт</span>}>
        <span>оклад виден</span>
      </Can>
    </div>
  )
}

describe('useAuth и <Can>', () => {
  it('у сотрудника без risk.read блок скрыт', async () => {
    mockMe(employeeMe)
    renderWithAuth(<Probe />)

    expect(await screen.findByText('оклад скрыт')).toBeInTheDocument()
    expect(screen.getByTestId('risk')).toHaveTextContent('нет')
    expect(screen.queryByText('блок риска')).not.toBeInTheDocument()
    expect(screen.queryByText('оклад виден')).not.toBeInTheDocument()
  })

  it('учитывает область видимости: TEAM не даёт доступ со scope ALL', async () => {
    mockMe(managerMe)
    renderWithAuth(<Probe />)

    expect(await screen.findByText('блок риска')).toBeInTheDocument()
    expect(screen.getByTestId('scope')).toHaveTextContent('TEAM')
    expect(screen.queryByText('риск по всей организации')).not.toBeInTheDocument()
  })

  it('руководитель не видит оклад даже при собственном risk.read', async () => {
    mockMe(managerMe)
    renderWithAuth(<Probe />)

    expect(await screen.findByText('оклад скрыт')).toBeInTheDocument()
    expect(screen.queryByText('оклад виден')).not.toBeInTheDocument()
  })
})
