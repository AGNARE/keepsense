import { useCallback, useEffect, useMemo, useRef } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '@/app/auth'
import { useDepartments, useEmployees } from '@/api/hooks'
import type { EmployeeListParams } from '@/api/types'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  PageHeader,
  Segmented,
  TableSkeleton,
} from '@/design/ui'
import { EMPLOYEE_STATUSES, GRADES, meta, money, plural } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import { enumParam, intParam, useUrlState } from '@/shared/url'
import styles from './PeoplePage.module.css'

const SORT_FIELDS = ['fullName', 'departmentId', 'grade', 'hireDate'] as const
const GRADES_ORDER = ['JUNIOR', 'MIDDLE', 'SENIOR', 'LEAD'] as const
const STATUSES = ['ACTIVE', 'ON_LEAVE', 'LEFT'] as const
const DIRECTIONS = ['asc', 'desc'] as const
const DENSITIES = ['comfortable', 'compact'] as const

type SortField = (typeof SORT_FIELDS)[number]

const SORT_LABELS: Record<SortField, string> = {
  fullName: 'По имени',
  departmentId: 'По подразделению',
  grade: 'По грейду',
  hireDate: 'По дате приёма',
}

/** UX-EM-1 / UX-MG-2: список сотрудников. Все фильтры, сортировка и страница живут в URL. */
export function PeoplePage() {
  const { has, me, scopeOf } = useAuth()
  const { params, update } = useUrlState()

  const query = params.get('query') ?? ''
  const department = params.get('department') ?? ''
  const grade = enumParam(params, 'grade', GRADES_ORDER)
  const status = enumParam(params, 'status', STATUSES)
  const sort = enumParam(params, 'sort', SORT_FIELDS, 'fullName')
  const dir = enumParam(params, 'dir', DIRECTIONS, 'asc')
  const density = enumParam(params, 'density', DENSITIES, 'comfortable')
  const page = intParam(params, 'page', 0)
  const size = intParam(params, 'size', 25)
  const scope = scopeOf('employee.read') === 'TEAM' && params.get('scope') === 'team' ? 'team' : 'all'

  const commitQuery = useCallback(
    (value: string) => update({ query: value || null }, { resetPage: true }),
    [update],
  )

  const request = useMemo<EmployeeListParams & Record<string, unknown>>(
    () => ({
      query: query.trim() || undefined,
      departmentId: department || undefined,
      grade: grade || undefined,
      status: status || undefined,
      page,
      size,
      sort: `${sort},${dir}`,
    }),
    [query, department, grade, status, page, size, sort, dir],
  )

  const employees = useEmployees(request)
  const departments = useDepartments()
  const departmentNames = useMemo(
    () => new Map((departments.data ?? []).map((item) => [item.id, item.name])),
    [departments.data],
  )

  const total = employees.data?.total ?? 0
  const rows = employees.data?.items ?? []
  const pageCount = Math.max(1, Math.ceil(total / size))
  const hasFilters = Boolean(query || department || grade || status)
  const salaryVisible = has('salary.read')
  const canTeamScope = scopeOf('employee.read') === 'TEAM'

  return (
    <div className={styles.page}>
      <PageHeader
        title={scope === 'team' ? 'Моя команда' : 'Люди'}
        subtitle={
          scope === 'team'
            ? 'Прямые и косвенные подчинённые. Уровень внимания и действия — в карточке сотрудника.'
            : 'Список сотрудников организации: поиск, фильтры и пагинация. Колонки зависят от ваших прав.'
        }
        crumbs={[{ label: 'Главная', to: '/' }, { label: scope === 'team' ? 'Моя команда' : 'Люди' }]}
        actions={
          has('user.manage') ? (
            <Link to="/system/users">
              <Button variant="outline" size="sm">
                Пригласить сотрудника
              </Button>
            </Link>
          ) : null
        }
        badge={<Badge tone="outline">{total ? `${total} ${plural(total, 'сотрудник', 'сотрудника', 'сотрудников')}` : 'Нет данных'}</Badge>}
      />

      <div className="ks-row" style={{ gap: 10, flexWrap: 'wrap' }}>
        {canTeamScope ? (
          <>
            <Segmented
              label="Область видимости"
              items={[
                { id: 'team', label: 'Моя команда' },
                { id: 'all', label: 'Все доступные' },
              ]}
              value={scope}
              onChange={(value) => update({ scope: value === 'team' ? 'team' : null, page: null })}
            />
            <span className="ks-xs">
              {scope === 'team'
                ? 'Область ограничена вашей командой на сервере.'
                : 'Доступны сотрудники вашей команды — доступ к остальным определяет сервер.'}
            </span>
          </>
        ) : (
          <span className="ks-xs">Область видимости определяется вашей ролью на сервере.</span>
        )}
      </div>

      <Card tight>
        <div className={styles.toolbar}>
          <div className={styles.searchBox}>
            <span aria-hidden>⌕</span>
            <SearchInput initial={query} onCommit={commitQuery} />          </div>

          <label className={styles.control}>
            <span className="ks-visually-hidden">Подразделение</span>
            <select
              className="ks-select"
              value={department}
              aria-label="Фильтр по подразделению"
              onChange={(event) => update({ department: event.target.value || null }, { resetPage: true })}
            >
              <option value="">Все подразделения</option>
              {(departments.data ?? []).map((item) => (
                <option key={item.id} value={item.id}>
                  {item.name}
                </option>
              ))}
            </select>
          </label>

          <label className={styles.control}>
            <span className="ks-visually-hidden">Грейд</span>
            <select
              className="ks-select"
              value={grade}
              aria-label="Фильтр по грейду"
              onChange={(event) => update({ grade: event.target.value || null }, { resetPage: true })}
            >
              <option value="">Все грейды</option>
              {GRADES_ORDER.map((code) => (
                <option key={code} value={code}>
                  {meta(GRADES, code).label}
                </option>
              ))}
            </select>
          </label>

          <label className={styles.control}>
            <span className="ks-visually-hidden">Статус</span>
            <select
              className="ks-select"
              value={status}
              aria-label="Фильтр по статусу"
              onChange={(event) => update({ status: event.target.value || null }, { resetPage: true })}
            >
              <option value="">Все статусы</option>
              {STATUSES.map((code) => (
                <option key={code} value={code}>
                  {meta(EMPLOYEE_STATUSES, code).label}
                </option>
              ))}
            </select>
          </label>

          <label className={styles.control}>
            <span className="ks-visually-hidden">Сортировка</span>
            <select
              className="ks-select"
              value={`${sort}:${dir}`}
              aria-label="Сортировка"
              onChange={(event) => {
                const [field, direction] = event.target.value.split(':')
                update({ sort: field ?? 'fullName', dir: direction ?? 'asc' }, { resetPage: true })
              }}
            >
              {SORT_FIELDS.map((field) => (
                <option key={`${field}:asc`} value={`${field}:asc`}>
                  {SORT_LABELS[field]} · по возрастанию
                </option>
              ))}
              {SORT_FIELDS.map((field) => (
                <option key={`${field}:desc`} value={`${field}:desc`}>
                  {SORT_LABELS[field]} · по убыванию
                </option>
              ))}
            </select>
          </label>

          <Segmented
            label="Плотность таблицы"
            items={[
              { id: 'comfortable', label: 'Свободно' },
              { id: 'compact', label: 'Плотно' },
            ]}
            value={density}
            onChange={(value) => update({ density: value })}
          />

          {hasFilters ? (
            <Button
              variant="ghost"
              size="sm"
              onClick={() =>
                update({ query: null, department: null, grade: null, status: null, page: null })
              }
            >
              Сбросить фильтры
            </Button>
          ) : null}

          <span className="ks-grow" />
          <label className="ks-xs" style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            На странице
            <select
              className="ks-select"
              style={{ width: 76, minHeight: 30 }}
              value={size}
              aria-label="Размер страницы"
              onChange={(event) => update({ size: Number(event.target.value), page: null })}
            >
              {[25, 50, 100].map((value) => (
                <option key={value} value={value}>
                  {value}
                </option>
              ))}
            </select>
          </label>
        </div>

        {employees.isLoading ? (
          <TableSkeleton rows={8} />
        ) : employees.isError ? (
          <ErrorState
            title="Не удалось загрузить список сотрудников"
            message={errorText(employees.error)}
            onRetry={() => void employees.refetch()}
          />
        ) : rows.length === 0 ? (
          hasFilters ? (
            <EmptyState
              icon="⌕"
              title="Ничего не найдено"
              description="Под выбранные фильтры нет сотрудников. Измените условия или сбросьте их."
              action={
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() =>
                    update({ query: null, department: null, grade: null, status: null, page: null })
                  }
                >
                  Сбросить фильтры
                </Button>
              }
            />
          ) : (
            <EmptyState
              icon="☰"
              title="Пока нет сотрудников"
              description="Сотрудники появятся после приглашения или импорта. Приглашение создаёт учётную запись и карточку одновременно."
              action={
                has('user.manage') ? (
                  <Link to="/system/users">
                    <Button size="sm">Пригласить первого сотрудника</Button>
                  </Link>
                ) : null
              }
            />
          )
        ) : (
          <div className="ks-table-wrap">
            <table className={`ks-table${density === 'compact' ? ' ks-table--compact' : ''}`} aria-label="Список сотрудников">
              <caption className="ks-visually-hidden">
                Сотрудники организации: {total} {plural(total, 'запись', 'записи', 'записей')}, страница {page + 1} из{' '}
                {pageCount}
              </caption>
              <thead>
                <tr>
                  <th scope="col" aria-sort={sort === 'fullName' ? (dir === 'asc' ? 'ascending' : 'descending') : 'none'}>
                    <SortButton
                      label="Сотрудник"
                      field="fullName"
                      active={sort}
                      direction={dir}
                      onSort={() => update({ sort: 'fullName', dir: sort === 'fullName' && dir === 'asc' ? 'desc' : 'asc' })}
                    />
                  </th>
                  <th scope="col">Подразделение</th>
                  <th scope="col">Должность</th>
                  <th scope="col" aria-sort={sort === 'grade' ? (dir === 'asc' ? 'ascending' : 'descending') : 'none'}>
                    <SortButton
                      label="Грейд"
                      field="grade"
                      active={sort}
                      direction={dir}
                      onSort={() => update({ sort: 'grade', dir: sort === 'grade' && dir === 'asc' ? 'desc' : 'asc' })}
                    />
                  </th>
                  <th scope="col">Статус</th>
                  <th scope="col">Руководитель</th>
                  <th scope="col" className="ks-table__num">
                    <SortButton
                      label="Стаж"
                      field="hireDate"
                      active={sort}
                      direction={dir}
                      align="right"
                      onSort={() => update({ sort: 'hireDate', dir: sort === 'hireDate' && dir === 'asc' ? 'desc' : 'asc' })}
                    />
                  </th>
                  {salaryVisible ? (
                    <th scope="col" className="ks-table__num">
                      Оклад
                    </th>
                  ) : null}
                </tr>
              </thead>
              <tbody>
                {rows.map((employee) => (
                  <tr key={employee.id}>
                    <td>
                      <div className={styles.person}>
                        <span className={styles.avatar} aria-hidden>
                          {initials(employee.fullName)}
                        </span>
                        <span className={styles.personText}>
                          <Link to={`/people/${employee.id}`} className={styles.personName}>
                            {employee.fullName}
                          </Link>
                          {employee.email ? <span className={styles.personMeta}>{employee.email}</span> : null}
                        </span>
                      </div>
                    </td>
                    <td>{departmentNames.get(employee.departmentId ?? '') ?? employee.departmentName ?? '—'}</td>
                    <td>{employee.position ?? '—'}</td>
                    <td>
                      <Badge>{meta(GRADES, employee.grade).label}</Badge>
                    </td>
                    <td>
                      <Badge tone={meta(EMPLOYEE_STATUSES, employee.status).tone}>
                        {meta(EMPLOYEE_STATUSES, employee.status).label}
                      </Badge>
                    </td>
                    <td>{employee.managerName ?? '—'}</td>
                    <td className="ks-table__num ks-nums">{tenure(employee.tenureMonths)}</td>
                    {salaryVisible ? (
                      <td className="ks-table__num ks-nums">
                        {employee.salary ? money(employee.salary, me?.organization.currency) : '—'}
                      </td>
                    ) : null}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {!employees.isLoading && !employees.isError && rows.length > 0 ? (
          <div className={styles.pagination}>
            <span className="ks-xs">
              Показано {page * size + 1}–{Math.min((page + 1) * size, total)} из {total}
            </span>
            <div className="ks-row" style={{ gap: 8 }}>
              <Button
                variant="outline"
                size="sm"
                disabled={page === 0}
                onClick={() => update({ page: page - 1 === 0 ? null : page - 1 })}
              >
                Назад
              </Button>
              <span className="ks-xs ks-nums">
                {page + 1} / {pageCount}
              </span>
              <Button
                variant="outline"
                size="sm"
                disabled={page + 1 >= pageCount}
                onClick={() => update({ page: page + 1 })}
              >
                Вперёд
              </Button>
            </div>
          </div>
        ) : null}
      </Card>

      {!salaryVisible ? (
        <p className="ks-xs">
          Оклад и суммы премий видны только владельцу, HR и самому сотруднику — руководитель видит уровень поощрения без
          суммы.
        </p>
      ) : null}
    </div>
  )
}

function SearchInput({ initial, onCommit }: { initial: string; onCommit: (value: string) => void }) {
  const inputRef = useRef<HTMLInputElement>(null)
  const timerRef = useRef<number | null>(null)
  const commitRef = useRef(onCommit)

  useEffect(() => {
    commitRef.current = onCommit
  }, [onCommit])

  // Внешнее изменение URL (например, «назад») отражается в поле без потери фокуса.
  useEffect(() => {
    const input = inputRef.current
    if (input && input.value.trim() !== initial.trim()) input.value = initial
  }, [initial])

  useEffect(
    () => () => {
      if (timerRef.current !== null) window.clearTimeout(timerRef.current)
    },
    [],
  )

  return (
    <input
      ref={inputRef}
      className="ks-input"
      type="search"
      defaultValue={initial}
      placeholder="Имя, должность или почта"
      aria-label="Поиск сотрудников"
      onChange={(event) => {
        const next = event.target.value
        if (timerRef.current !== null) window.clearTimeout(timerRef.current)
        timerRef.current = window.setTimeout(() => commitRef.current(next.trim()), 350)
      }}
    />
  )
}

function SortButton({
  label,
  field,
  active,
  direction,
  align,
  onSort,
}: {
  label: string
  field: SortField
  active: SortField
  direction: string
  align?: 'right'
  onSort: () => void
}) {
  const isActive = active === field
  return (
    <button
      type="button"
      className={`${styles.sortButton}${isActive ? ` ${styles.sortButtonActive}` : ''}`}
      style={align === 'right' ? { marginLeft: 'auto' } : undefined}
      onClick={onSort}
      aria-label={`${label}: сортировать ${isActive && direction === 'asc' ? 'по убыванию' : 'по возрастанию'}`}
    >
      {label}
      <span aria-hidden className={styles.sortMark}>
        {isActive ? (direction === 'asc' ? '↑' : '↓') : '↕'}
      </span>
    </button>
  )
}

function initials(name: string): string {
  return (
    name
      .split(' ')
      .filter(Boolean)
      .slice(0, 2)
      .map((part) => part[0]?.toUpperCase() ?? '')
      .join('') || '—'
  )
}

function tenure(months: number): string {
  if (!months) return '—'
  if (months < 12) return `${months} мес.`
  const years = Math.floor(months / 12)
  const rest = months % 12
  return rest ? `${years} г. ${rest} мес.` : `${years} ${plural(years, 'год', 'года', 'лет')}`
}
