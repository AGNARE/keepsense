import type { ReactNode } from 'react'
import { render } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { http, HttpResponse } from 'msw'
import { AuthProvider } from '@/app/auth'
import { ToastProvider } from '@/design/ui'
import type { MeResponse } from '@/api/types'
import { server } from './server'

export function createTestClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0, refetchOnWindowFocus: false },
      mutations: { retry: false },
    },
  })
}

/** Рендер с реальными провайдерами: query-кеш, роутер и AuthProvider (GET /me через MSW). */
export function renderWithAuth(
  ui: ReactNode,
  { route = '/' }: { route?: string } = {},
): ReturnType<typeof render> & { client: QueryClient } {
  const client = createTestClient()
  const result = render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[route]}>
        <AuthProvider>
          <ToastProvider>{ui}</ToastProvider>
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return { ...result, client }
}

export function mockMe(me: MeResponse): void {
  server.use(http.get('/api/v1/me', () => HttpResponse.json(me)))
}

export function problem(status: number, code: string, detail: string): Response {
  return HttpResponse.json({ status, code, detail, title: 'Ошибка' }, { status })
}
