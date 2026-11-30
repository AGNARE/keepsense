import { createContext, useCallback, useContext, useMemo, type ReactNode } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { request, resetCsrf, ApiError } from '@/api/client'
import type { MeResponse, Scope } from '@/api/types'

interface AuthValue {
  me: MeResponse | null
  loading: boolean
  error: ApiError | null
  login: (email: string, password: string) => Promise<MeResponse>
  logout: () => Promise<void>
  refresh: () => Promise<void>
  has: (permission: string, scope?: Scope) => boolean
  scopeOf: (permission: string) => Scope | null
  setMe: (me: MeResponse) => void
}

const AuthContext = createContext<AuthValue | null>(null)

const SCOPE_RANK: Record<Scope, number> = { SELF: 1, TEAM: 2, ALL: 3 }

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const meQuery = useQuery<MeResponse | null, ApiError>({
    queryKey: ['me'],
    queryFn: async () => {
      try {
        return await request<MeResponse>('/me')
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) return null
        throw error
      }
    },
    retry: false,
    staleTime: 30_000,
    refetchOnWindowFocus: false,
  })

  const login = useCallback(
    async (email: string, password: string) => {
      resetCsrf()
      const me = await request<MeResponse>('/auth/login', { method: 'POST', body: { email, password } })
      queryClient.setQueryData(['me'], me)
      return me
    },
    [queryClient],
  )

  const logout = useCallback(async () => {
    try {
      await request<void>('/auth/logout', { method: 'POST' })
    } finally {
      resetCsrf()
      queryClient.setQueryData(['me'], null)
      queryClient.clear()
    }
  }, [queryClient])

  const refresh = useCallback(async () => {
    await meQuery.refetch()
  }, [meQuery])

  const setMe = useCallback(
    (me: MeResponse) => {
      queryClient.setQueryData(['me'], me)
    },
    [queryClient],
  )

  const value = useMemo<AuthValue>(() => {
    const me = meQuery.data ?? null
    const permissions = new Map<string, Scope>((me?.permissions ?? []).map((item) => [item.code, item.scope]))
    return {
      me,
      loading: meQuery.isLoading,
      error: meQuery.error ?? null,
      login,
      logout,
      refresh,
      setMe,
      has: (permission: string, scope?: Scope) => {
        const actual = permissions.get(permission)
        if (!actual) return false
        if (!scope) return true
        return SCOPE_RANK[actual] >= SCOPE_RANK[scope]
      },
      scopeOf: (permission: string) => permissions.get(permission) ?? null,
    }
  }, [meQuery.data, meQuery.isLoading, meQuery.error, login, logout, refresh, setMe])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthValue {
  const context = useContext(AuthContext)
  if (!context) throw new Error('useAuth должен использоваться внутри AuthProvider')
  return context
}

/** Компонент-обёртка: показывает children только при наличии права (UX-3). */
export function Can({
  permission,
  scope,
  fallback = null,
  children,
}: {
  permission: string
  scope?: Scope
  fallback?: ReactNode
  children: ReactNode
}) {
  const { has } = useAuth()
  return <>{has(permission, scope) ? children : fallback}</>
}
