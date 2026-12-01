import { useEffect, useMemo, useRef } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '@/app/auth'
import { useDepartments, useRisk } from '@/api/hooks'
import type { RadarRow, RiskLevel } from '@/api/types'
import {
  Badge,
  Banner,
  Button,
  Card,
  EmptyState,
  EnumBadge,
  ErrorState,
  LinkButton,
  PageHeader,
  Pagination,
  Progress,
  Stat,
  TableSkeleton,
  Trend,
} from '@/design/ui'
import { FEATURES, RISK_LEVELS, SEGMENTS, labelOf, meta, money, number, plural } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import { enumParam, intParam, useUrlState } from '@/shared/url'
import styles from './RiskRadarPage.module.css'

const LEVELS = ['HIGH', 'MEDIUM', 'LOW', 'NONE'] as const
const SORTS = ['score', 'trend'] as const
const DIRECTIONS = ['asc', 'desc'] as const
const ACTION_FILTERS = ['true', 'false'] as const

/** Стабильная пустая ссылка: иначе useMemo ниже пересчитывается на каждом рендере. */
const EMPTY_ROWS: RadarRow[] = []

const SORT_LABELS: Record<(typeof SORTS)[number], string> = {
  score: 'По баллу',
  trend: 'По тренду за 30 дней',
}

/** UX-HR-2 / FR-RSK-4: радар рисков. Все фильтры, сортировка и страница живут в URL. */
export function RiskRadarPage() {
  const { has, me } = useAuth()
  const navigate = useNavigate()
  const { params, update } = useUrlState()

  const levels = params.getAll('level').filter((value): value is RiskLevel => (LEVELS as readonly string[]).includes(value))
  const departmentId = params.get('departmentId') ?? ''
  const actionFilter = enumParam(params, 'hasActiveAction', ACTION_FILTERS)
  const sort = enumParam(params, 'sort', SORTS, 'score')
  const dir = enumParam(params, 'dir', DIRECTIONS, 'desc')
  const query = params.get('query') ?? ''
  const page = intParam(params, 'page', 0)
  const size = intParam(params, 'size', 25)
  const searching = query.trim().length > 0

  const request = useMemo(
    () => ({
      level: levels,
      departmentId: departmentId || undefined,
      hasActiveAction: actionFilter || undefined,
      sort: `${sort},${dir}`,
      // Сервер не умеет искать по имени: в режиме поиска берём максимум строк и фильтруем на клиенте.
      page: searching ? 0 : page,
      size: searching ? 100 : size,
    }),
    [levels, departmentId, actionFilter, sort, dir, searching, page, size],
  )

  const risk = useRisk(request)
  const departments = useDepartments()

  const rows = risk.data?.rows.items ?? EMPTY_ROWS
  const totals = risk.data?.totals
  const total = risk.data?.rows.total ?? 0

  const visibleRows = useMemo(() => {
    const needle = query.trim().toLowerCase()
    if (!needle) return rows
    return rows.filter((row) =>
      [row.employeeName, row.position, row.departmentName].filter(Boolean).join(' ').toLowerCase().includes(needle),
    )
  }, [rows, query])

  // Плашка только для строк, где расчёт действительно делался правилами: NONE (мало данных) не вызывает ML,
  // поэтому его источник FALLBACK — это не «ML недоступен» (FR-RSK-8).
  const fallback = rows.some((row) => row.source === 'FALLBACK' && row.level !== 'NONE')
  const hasFilters = Boolean(levels.length || departmentId || actionFilter || query.trim())
  const currency = me?.organization.currency ?? 'KGS'
  const salaryVisible = has('salary.read')

  const toggleLevel = (level: RiskLevel) => {
    const next = levels.includes(level) ? levels.filter((item) => item !== level) : [...levels, level]
    update({ level: next }, { resetPage: true })
  }

  const resetFilters = () =>
    update({ level: null, departmentId: null, hasActiveAction: null, query: null, page: null })

  return (
    <div className={styles.page}>
      <PageHeader
        title="Радар рисков"
        subtitle="Уровень внимания, динамика за 30 дней и главный фактор по каждому сотруднику. Оценка не используется для наказания — решение принимает человек."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Радар рисков' }]}
        badge={
          <Badge tone="outline">
            {total ? `${total} ${plural(total, 'сотрудник', 'сотрудника', 'сотрудников')}` : 'Нет оценок'}
          </Badge>
        }
        actions={
          <LinkButton to="/risk/simulate" variant="outline" size="sm">
            Что если
          </LinkButton>
        }
      />

      <div className={styles.kpiRow}>
        <Stat
          label="Высокий уровень внимания"
          value={number(totals?.high)}
          tone={totals?.high ? 'danger' : 'neutral'}
          hint="Сейчас, в вашей области видимости"
        />
        <Stat label="Средний уровень" value={number(totals?.medium)} tone="warn" hint="Держим в поле зрения" />
        <Stat
          label="Без оценки"
          value={number(totals?.none)}
          hint={`Мало данных: меньше 4 из 7 признаков`}
        />
        {salaryVisible ? (
          <Stat
            label="Стоимость под риском"
            value={totals?.costUnderRisk ? money(totals.costUnderRisk, currency) : '—'}
            hint="Оценочно, на основе настроек"
          />
        ) : (
          <Stat label="Всего сотрудников" value={number(totals?.total)} hint="Оклады и суммы видны только владельцу и HR" />
        )}
      </div>

      {fallback ? (
        <Banner tone="warn" title="Расчёт выполнен упрощённым способом (ML недоступен)">
          Баллы и уровни посчитаны локальными правилами. Они сопоставимы между собой, но могут отличаться от
          расчёта моделью — после восстановления ML-сервиса оценка пересчитается автоматически.
        </Banner>
      ) : null}

      <Card tight>
        <div className={styles.toolbar}>
          <div className={styles.searchBox}>
            <span aria-hidden>⌕</span>
            <SearchInput initial={query} onCommit={(value) => update({ query: value || null }, { resetPage: true })} />
          </div>

          <div className={styles.levelFilter} role="group" aria-label="Фильтр по уровню внимания">
            {LEVELS.map((level) => (
              <button
                key={level}
                type="button"
                className={styles.levelChip}
                aria-pressed={levels.includes(level)}
                onClick={() => toggleLevel(level)}
              >
                {meta(RISK_LEVELS, level).label}
              </button>
            ))}
          </div>

          <label className={styles.control}>
            <span className="ks-visually-hidden">Подразделение</span>
            <select
              className="ks-select"
              value={departmentId}
              aria-label="Фильтр по подразделению"
              onChange={(event) => update({ departmentId: event.target.value || null }, { resetPage: true })}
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
            <span className="ks-visually-hidden">Наличие действия</span>
            <select
              className="ks-select"
              value={actionFilter}
              aria-label="Фильтр по наличию активного действия"
              onChange={(event) => update({ hasActiveAction: event.target.value || null }, { resetPage: true })}
            >
              <option value="">Любое действие</option>
              <option value="false">Без активного действия</option>
              <option value="true">С активным действием</option>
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
                update({ sort: field ?? 'score', dir: direction ?? 'desc' }, { resetPage: true })
              }}
            >
              {SORTS.map((field) => (
                <option key={`${field}:desc`} value={`${field}:desc`}>
                  {SORT_LABELS[field]} · по убыванию
                </option>
              ))}
              {SORTS.map((field) => (
                <option key={`${field}:asc`} value={`${field}:asc`}>
                  {SORT_LABELS[field]} · по возрастанию
                </option>
              ))}
            </select>
          </label>

          {hasFilters ? (
            <Button variant="ghost" size="sm" onClick={resetFilters}>
              Сбросить фильтры
            </Button>
          ) : null}
        </div>

        {risk.isLoading ? (
          <TableSkeleton rows={8} />
        ) : risk.isError ? (
          <ErrorState
            title="Не удалось загрузить радар рисков"
            message={errorText(risk.error)}
            onRetry={() => void risk.refetch()}
          />
        ) : visibleRows.length === 0 ? (
          hasFilters ? (
            <EmptyState
              icon="⌕"
              title="Ничего не найдено"
              description={
                searching
                  ? 'Поиск идёт по загруженной странице радара. Измените запрос или сбросьте фильтры.'
                  : 'Под выбранные условия нет сотрудников. Измените фильтры или сбросьте их.'
              }
              action={
                <Button variant="outline" size="sm" onClick={resetFilters}>
                  Сбросить фильтры
                </Button>
              }
            />
          ) : (
            <EmptyState
              icon="◉"
              title="Оценок пока нет"
              description="Риск рассчитывается ночью и после изменений в задачах, часах и оценках. Если сотрудников ещё нет, начните с данных о людях."
              action={
                has('employee.read') ? (
                  <LinkButton to="/people" variant="outline" size="sm">
                    Открыть список людей
                  </LinkButton>
                ) : null
              }
            />
          )
        ) : (
          <div className="ks-table-wrap">
            <table className="ks-table ks-table--tight" aria-label="Радар рисков">
              <caption className="ks-visually-hidden">
                Сотрудники и уровень внимания: {visibleRows.length}{' '}
                {plural(visibleRows.length, 'строка', 'строки', 'строк')}
                {searching ? ' по результатам поиска' : `, страница ${page + 1}`}
              </caption>
              <thead>
                <tr>
                  <th scope="col">Сотрудник</th>
                  <th
                    scope="col"
                    className="ks-table__num"
                    aria-sort={sort === 'score' ? (dir === 'asc' ? 'ascending' : 'descending') : 'none'}
                  >
                    <SortButton
                      label="Балл"
                      field="score"
                      active={sort}
                      direction={dir}
                      align="right"
                      onSort={() => update({ sort: 'score', dir: sort === 'score' && dir === 'desc' ? 'asc' : 'desc' })}
                    />
                  </th>
                  <th scope="col">Уровень</th>
                  <th scope="col" aria-sort={sort === 'trend' ? (dir === 'asc' ? 'ascending' : 'descending') : 'none'}>
                    <SortButton
                      label="Тренд 30 дней"
                      field="trend"
                      active={sort}
                      direction={dir}
                      onSort={() => update({ sort: 'trend', dir: sort === 'trend' && dir === 'desc' ? 'asc' : 'desc' })}
                    />
                  </th>
                  <th scope="col">Главный фактор</th>
                  <th scope="col">Покрытие</th>
                  <th scope="col">Рекомендация</th>
                  <th scope="col">Действие</th>
                </tr>
              </thead>
              <tbody>
                {visibleRows.map((row) => (
                  <tr
                    key={row.employeeId}
                    className={styles.row}
                    onClick={() => navigate(`/people/${row.employeeId}?tab=signals`)}
                  >
                    <td>
                      <div className={styles.person}>
                        <span className={styles.avatar} aria-hidden>
                          {initials(row.employeeName)}
                        </span>
                        <span className={styles.personText}>
                          <Link
                            to={`/people/${row.employeeId}?tab=signals`}
                            className={styles.personName}
                            onClick={(event) => event.stopPropagation()}
                          >
                            {row.employeeName}
                          </Link>
                          <span className={styles.personMeta}>
                            {[row.position, row.departmentName].filter(Boolean).join(' · ') || 'Должность не указана'}
                          </span>
                        </span>
                      </div>
                    </td>
                    <td className="ks-table__num">
                      {row.score === null ? (
                        <span className="ks-xs">—</span>
                      ) : (
                        <span className={styles.score}>{number(row.score)}</span>
                      )}
                    </td>
                    <td>
                      <EnumBadge dictionary={RISK_LEVELS} code={row.level} />
                    </td>
                    <td>
                      <Trend value={row.trend30} positiveIsGood={false} label="Изменение балла за 30 дней" />
                    </td>
                    <td>{featureLabel(row.topFactor)}</td>
                    <td>
                      <div className={styles.coverage}>
                        <span className="ks-nums ks-xs">
                          {row.coverage} из {Object.keys(FEATURES).length}
                        </span>
                        <Progress
                          value={row.coverage}
                          max={Object.keys(FEATURES).length}
                          label={`Покрытие данных: ${row.coverage} из ${Object.keys(FEATURES).length}`}
                          tone={row.coverage >= 4 ? 'ok' : 'warn'}
                          height={5}
                        />
                      </div>
                    </td>
                    <td>
                      <EnumBadge
                        dictionary={SEGMENTS}
                        code={row.recommendationSegment}
                        title={row.recommendationText ?? undefined}
                      />
                    </td>
                    <td>
                      {row.hasActiveAction ? (
                        <Badge tone="ok">есть действие</Badge>
                      ) : (
                        <Badge tone="outline">нет действия</Badge>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {searching && !risk.isLoading && !risk.isError && visibleRows.length > 0 ? (
          <div className={styles.searchNote} role="status">
            Найдено {visibleRows.length} из {rows.length} загруженных строк. Поиск по всей выборке появится, когда сервер
            поддержит фильтр по имени.
          </div>
        ) : null}

        {!searching && !risk.isLoading && !risk.isError && visibleRows.length > 0 ? (
          <Pagination
            page={page}
            size={size}
            total={total}
            onPageChange={(next) => update({ page: next === 0 ? null : next })}
            onSizeChange={(next) => update({ size: next, page: null })}
          />
        ) : null}
      </Card>

      <p className="ks-xs">
        Покрытие — сколько признаков рассчитано по факту, а не по значению по умолчанию. При покрытии ниже 4 из 7
        уровень показывается как «Нет оценки».{' '}
        <Link to="/people">Открыть карточку сотрудника</Link>, чтобы увидеть факторы и чего не хватает.
      </p>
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
      placeholder="Имя или должность"
      aria-label="Поиск по радару"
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
  field: (typeof SORTS)[number]
  active: string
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
      onClick={(event) => {
        event.stopPropagation()
        onSort()
      }}
      aria-label={`${label}: сортировать ${isActive && direction === 'desc' ? 'по возрастанию' : 'по убыванию'}`}
    >
      {label}
      <span aria-hidden className={styles.sortMark}>
        {isActive ? (direction === 'asc' ? '↑' : '↓') : '↕'}
      </span>
    </button>
  )
}

function featureLabel(code: string | null | undefined): string {
  if (!code) return '—'
  return labelOf(FEATURES, code)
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
