import { useEffect, useMemo, useState } from 'react'
import { NavLink, Outlet, useLocation, useNavigate, Link } from 'react-router-dom'
import clsx from 'clsx'
import { useAuth } from './auth'
import { NAV, type NavItem } from './routes'
import { Button, Badge } from '@/design/ui'
import { useMarkNotifications, useNotifications } from '@/api/hooks'
import { ROLES, NOTIFICATION_TYPES, formatDate, meta } from '@/shared/enums'
import styles from './AppLayout.module.css'

export function AppLayout() {
  const { me, logout, has } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [sidebarOpen, setSidebarOpen] = useState(false)
  const [bellOpen, setBellOpen] = useState(false)
  const [userMenu, setUserMenu] = useState(false)
  const notifications = useNotifications()
  const markRead = useMarkNotifications()

  useEffect(() => {
    setSidebarOpen(false)
    setBellOpen(false)
    setUserMenu(false)
  }, [location.pathname])

  const sections = useMemo(
    () =>
      NAV.map((section) => ({
        ...section,
        items: section.items.filter((item) => visible(item, has, me?.user.role)),
      })).filter((section) => section.items.length > 0),
    [has, me?.user.role],
  )

  const unread = (notifications.data ?? []).filter((item) => !item.readAt).length
  const queueCounts = me?.queueCounts ?? {}

  const badgeFor = (item: NavItem): number | null => {
    if (item.to === '/') return queueCounts.toDecide ?? null
    if (item.to === '/actions') return queueCounts.toApprove ?? null
    return null
  }

  return (
    <div className={styles.shell}>
      <aside className={clsx(styles.sidebar, sidebarOpen && styles.sidebarOpen)}>
        <div className={styles.brand}>
          <div className={styles.logo}>K</div>
          <div className="ks-col" style={{ gap: 1 }}>
            <span className={styles.brandName}>KeepSense</span>
            <span className={styles.orgName} title={me?.organization.name}>
              {me?.organization.name}
            </span>
          </div>
        </div>

        <nav className={styles.nav} aria-label="Основная навигация">
          {sections.map((section) => (
            <div key={section.id} className={styles.navSection}>
              {section.title ? <div className={clsx(styles.navTitle, 'ks-micro')}>{section.title}</div> : null}
              {section.items.map((item) => {
                const count = badgeFor(item)
                return (
                  <NavLink
                    key={item.to}
                    to={item.to}
                    end={item.end}
                    className={styles.navLink}
                    aria-current={location.pathname === item.to ? 'page' : undefined}
                  >
                    <span className={styles.navIcon} aria-hidden>
                      {item.icon}
                    </span>
                    {item.label}
                    {count ? <span className={clsx(styles.navCount, 'ks-nums')}>{count}</span> : null}
                  </NavLink>
                )
              })}
            </div>
          ))}
        </nav>

        <div className={styles.sideFooter}>
          <button type="button" className={styles.userRow} onClick={() => setUserMenu((value) => !value)}>
            <span className={styles.avatar}>{initials(me?.user.fullName)}</span>
            <span className="ks-col" style={{ gap: 0, minWidth: 0 }}>
              <span style={{ fontWeight: 600, fontSize: 12.5, overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {me?.user.fullName}
              </span>
              <span className="ks-xs">{meta(ROLES, me?.user.role).label}</span>
            </span>
          </button>
          {userMenu ? (
            <div className="ks-col" style={{ gap: 2, padding: '4px 0' }}>
              <NavLink to="/profile" className={styles.navLink}>
                <span className={styles.navIcon} aria-hidden>
                  ☺
                </span>
                Мой профиль
              </NavLink>
              <NavLink to="/me/data" className={styles.navLink}>
                <span className={styles.navIcon} aria-hidden>
                  ⓘ
                </span>
                Мои данные
              </NavLink>
              {has('action.read') ? (
                <NavLink to="/me/rewards" className={styles.navLink}>
                  <span className={styles.navIcon} aria-hidden>
                    ★
                  </span>
                  Мои поощрения
                </NavLink>
              ) : null}
              <button
                type="button"
                className={styles.navLink}
                style={{ border: 'none', background: 'none', cursor: 'pointer', textAlign: 'left' }}
                onClick={async () => {
                  await logout()
                  navigate('/login')
                }}
              >
                <span className={styles.navIcon} aria-hidden>
                  ⎋
                </span>
                Выйти
              </button>
            </div>
          ) : null}
        </div>
      </aside>

      <div className={styles.main}>
        {me?.features.demo ? (
          <div className={clsx('ks-banner ks-banner--warn', styles.demoBanner)}>
            <strong>Демо-режим.</strong> Данные вымышленные, пароли демонстрационные. Не используйте для работы с
            реальными сотрудниками.
          </div>
        ) : null}
        <header className={styles.header}>
          <div className="ks-row" style={{ gap: 10, flex: 1 }}>
            <Button
              variant="ghost"
              size="sm"
              className={styles.mobileMenu}
              aria-label="Открыть меню"
              onClick={() => setSidebarOpen((value) => !value)}
            >
              ☰
            </Button>
            <label className="ks-visually-hidden" htmlFor="global-search">
              Поиск сотрудника
            </label>
            <div className={styles.search}>
              <span aria-hidden>⌕</span>
              <input
                id="global-search"
                placeholder="Найти сотрудника по имени"
                onKeyDown={(event) => {
                  if (event.key === 'Enter') {
                    const value = (event.target as HTMLInputElement).value.trim()
                    navigate(`/people?query=${encodeURIComponent(value)}`)
                  }
                }}
              />
            </div>
          </div>
          <div className="ks-row" style={{ gap: 8 }}>
            <div className={styles.bellWrap}>
              <Button
                variant="ghost"
                size="sm"
                aria-label={unread ? `Уведомления, непрочитанных: ${unread}` : 'Уведомления'}
                onClick={() => setBellOpen((value) => !value)}
              >
                <span aria-hidden>🔔</span>
                {unread ? <span className={styles.bellDot} aria-hidden /> : null}
              </Button>
              {bellOpen ? (
                <div className={styles.popover} role="dialog" aria-label="Уведомления">
                  <div className={styles.popoverHead}>
                    <strong className="ks-h3">Уведомления</strong>
                    <Button
                      variant="ghost"
                      size="sm"
                      onClick={() => markRead.mutate(undefined)}
                      disabled={!unread}
                    >
                      Прочитать все
                    </Button>
                  </div>
                  {(notifications.data ?? []).length === 0 ? (
                    <div className="ks-empty" style={{ padding: 24 }}>
                      <span className="ks-xs">Пока нет уведомлений</span>
                    </div>
                  ) : (
                    (notifications.data ?? []).slice(0, 12).map((item) => {
                      const content = (
                        <div className={clsx(styles.notification, !item.readAt && styles.notificationUnread)}>
                          <div className="ks-row" style={{ justifyContent: 'space-between', gap: 8 }}>
                            <strong style={{ fontSize: 12.5 }}>{item.title}</strong>
                            <span className="ks-xs">{formatDate(item.createdAt, true)}</span>
                          </div>
                          {item.body ? <div className="ks-xs" style={{ marginTop: 3 }}>{item.body}</div> : null}
                          <div className="ks-micro" style={{ marginTop: 5 }}>
                            {NOTIFICATION_TYPES[item.type] ?? 'Уведомление'}
                          </div>
                        </div>
                      )
                      return item.link ? (
                        <Link key={item.id} to={item.link.replace('/app', '')} onClick={() => setBellOpen(false)}>
                          {content}
                        </Link>
                      ) : (
                        <div key={item.id}>{content}</div>
                      )
                    })
                  )}
                </div>
              ) : null}
            </div>
            <Badge tone="outline" title="Роль и организация">
              {meta(ROLES, me?.user.role).label}
            </Badge>
          </div>
        </header>

        <main className={styles.content}>
          <Outlet />
        </main>
      </div>
    </div>
  )
}

function visible(
  item: NavItem,
  has: (permission: string, scope?: 'ALL' | 'TEAM' | 'SELF') => boolean,
  role?: string,
): boolean {
  if (item.roles && role && !item.roles.includes(role as never)) return false
  if (item.permission && !has(item.permission)) return false
  if (item.permission && item.minScope && !has(item.permission, item.minScope)) return false
  if (item.anyOf && !item.anyOf.some((code) => has(code))) return false
  return true
}

function initials(name?: string): string {
  if (!name) return '—'
  return name
    .split(' ')
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]?.toUpperCase())
    .join('')
}
