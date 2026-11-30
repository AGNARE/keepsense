import { Navigate, Outlet, useLocation } from 'react-router-dom'
import type { ReactNode } from 'react'
import { useAuth } from './auth'
import { Skeleton } from '@/design/ui'

export function FullPageLoader() {
  return (
    <div className="ks-col" style={{ padding: 64, gap: 12, maxWidth: 720, margin: '0 auto' }} aria-busy>
      <Skeleton height={28} width={280} />
      <Skeleton height={16} width={420} />
      <Skeleton height={160} />
    </div>
  )
}

/** Неаутентифицированных уводит на /login с сохранением адреса возврата (раздел 3.7). */
export function RequireAuth() {
  const { me, loading } = useAuth()
  const location = useLocation()
  if (loading) return <FullPageLoader />
  if (!me) {
    const next = encodeURIComponent(location.pathname + location.search)
    return <Navigate to={`/login?next=${next}`} replace />
  }
  return <Outlet />
}

/** Прямой переход без права: страница «Недостаточно прав» без запроса данных (UX-ERR-2, UX-3). */
export function RequirePermission({ permission, anyOf }: { permission?: string; anyOf?: string[] }) {
  const { has, loading } = useAuth()
  if (loading) return <FullPageLoader />
  const allowed = permission ? has(permission) : anyOf ? anyOf.some((code) => has(code)) : true
  if (!allowed) return <ForbiddenPage />
  return <Outlet />
}

/** Проверка права для вложенного элемента (когда маршрут уже внутри общего layout). */
export function RequirePermissionChild({
  permission,
  children,
}: {
  permission: string
  children: ReactNode
}) {
  const { has, loading } = useAuth()
  if (loading) return <FullPageLoader />
  if (!has(permission)) return <ForbiddenPage />
  return <>{children}</>
}

export function ForbiddenPage() {  return (
    <div className="ks-card" style={{ maxWidth: 560, margin: '48px auto', padding: 28, textAlign: 'center' }}>
      <div style={{ fontSize: 34, marginBottom: 8 }} aria-hidden>
        ⛔
      </div>
      <h1 className="ks-h1">Недостаточно прав для этого раздела</h1>
      <p className="ks-sm ks-muted" style={{ marginTop: 8 }}>
        Раздел доступен другой роли. Если доступ нужен для работы, попросите HR изменить вашу роль.
      </p>
      <a className="ks-btn" style={{ marginTop: 18, display: 'inline-flex' }} href="/app/">
        На главную
      </a>
    </div>
  )
}
