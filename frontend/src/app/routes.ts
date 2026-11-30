import type { Role, Scope } from '@/api/types'

/** Пункт меню. Показывается только при наличии permission (UX-3): никаких мёртвых ссылок на 403. */
export interface NavItem {
  to: string
  label: string
  icon: string
  permission?: string
  anyOf?: string[]
  /** Минимальная область видимости права: сотрудник со scope SELF не видит пункт «Люди». */
  minScope?: Scope
  roles?: Role[]
  end?: boolean
}

export interface NavSection {
  id: string
  title?: string
  items: NavItem[]
}

export const NAV: NavSection[] = [
  {
    id: 'main',
    items: [{ to: '/', label: 'Моя очередь', icon: '◎', end: true }],
  },
  {
    id: 'people',
    title: 'Люди',
    items: [
      { to: '/people', label: 'Люди', icon: '☰', permission: 'employee.read', minScope: 'TEAM' },
      { to: '/risk', label: 'Радар рисков', icon: '◉', permission: 'risk.read' },
      { to: '/actions', label: 'Действия', icon: '✓', permission: 'action.read' },
      { to: '/one-on-ones', label: 'Встречи 1:1', icon: '⇄', permission: 'oneonone.read' },
      { to: '/ratings', label: 'Оценка за месяц', icon: '★', permission: 'rating.write' },
    ],
  },
  {
    id: 'work',
    title: 'Работа',
    items: [
      { to: '/projects', label: 'Проекты', icon: '▤', permission: 'project.read' },
      { to: '/me/tasks', label: 'Мои задачи', icon: '☑', roles: ['EMPLOYEE'] },
      { to: '/time', label: 'Часы и отсутствия', icon: '◷', permission: 'timeentry.write' },
      { to: '/surveys', label: 'Опросы', icon: '☺', anyOf: ['survey.take', 'survey.manage', 'survey.results.read'] },
    ],
  },
  {
    id: 'analytics',
    title: 'Аналитика',
    items: [
      { to: '/metrics', label: 'Метрики', icon: '∿', permission: 'metrics.read' },
      { to: '/metrics/outcomes', label: 'Результаты мер', icon: '↺', permission: 'metrics.read' },
    ],
  },
  {
    id: 'system',
    title: 'Система',
    items: [
      {
        to: '/system',
        label: 'Система',
        icon: '⚙',
        anyOf: ['org.settings.manage', 'user.manage', 'audit.read', 'import.run', 'budget.read'],
      },
    ],
  },
]

export const SYSTEM_TABS = [
  { to: '/system/settings', label: 'Настройки', permission: 'org.settings.manage' },
  { to: '/system/model', label: 'Модель', permission: 'model.select' },
  { to: '/system/budget', label: 'Бюджет', permission: 'budget.read' },
  { to: '/system/users', label: 'Пользователи', permission: 'user.manage' },
  { to: '/system/import', label: 'Импорт', permission: 'import.run' },
  { to: '/system/audit', label: 'Журнал', permission: 'audit.read' },
]
