import { NavLink, Navigate, Outlet } from 'react-router-dom'
import { useAuth } from '@/app/auth'
import { SYSTEM_TABS } from '@/app/routes'
import { ForbiddenPage } from '@/app/guards'
import { PageHeader } from '@/design/ui'
import styles from './SystemLayout.module.css'

/** Раздел «Система»: вкладки видны только по фактическим правам (UX-3, ТЗ 10.6). */
export function SystemLayout() {
  const { has } = useAuth()
  const tabs = SYSTEM_TABS.filter((tab) => has(tab.permission))

  return (
    <div className="ks-col" style={{ gap: 16 }}>
      <PageHeader
        title="Система"
        subtitle="Настройки организации, модель риска, бюджет, пользователи, импорт и журнал. Вкладки видны по вашим правам."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Система' }]}
      />
      <nav className={styles.tabs} aria-label="Разделы системы">
        {tabs.map((tab) => (
          <NavLink
            key={tab.to}
            to={tab.to}
            className={({ isActive }) => `${styles.tab}${isActive ? ` ${styles.tabActive}` : ''}`}
          >
            {tab.label}
          </NavLink>
        ))}
      </nav>
      <Outlet />
    </div>
  )
}

/** Индекс /system: открывает первую доступную вкладку, чтобы не показывать пустой экран. */
export function SystemIndex() {
  const { has, loading } = useAuth()
  if (loading) return null
  const first = SYSTEM_TABS.find((tab) => has(tab.permission))
  if (!first) return <ForbiddenPage />
  return <Navigate to={first.to} replace />
}
