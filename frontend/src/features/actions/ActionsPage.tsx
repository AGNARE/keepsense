import { useMemo } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '@/app/auth'
import { useActions, useBudgets, useEmployees } from '@/api/hooks'
import type { HrActionDto } from '@/api/types'
import { ApiError } from '@/api/client'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  EnumBadge,
  ErrorState,
  LinkButton,
  PageHeader,
  Pagination,
  Progress,
  Segmented,
  Stat,
  TableSkeleton,
  Tabs,
  tabIds,
} from '@/design/ui'
import {
  ACTION_STATUSES,
  ACTION_TYPES,
  REWARD_LEVELS,
  meta,
  money,
  plural,
} from '@/shared/enums'
import { errorText } from '@/shared/errors'
import { formatDateRu } from '@/shared/dates'
import { enumParam, intParam, useUrlState } from '@/shared/url'
import styles from './ActionsPage.module.css'

const TAB_IDS = ['proposed', 'active', 'closed', 'all'] as const
const TYPE_IDS = ['RETENTION_MEASURE', 'BONUS'] as const
const STATUS_IDS = ['PROPOSED', 'APPROVED', 'REJECTED', 'CANCELLED', 'DONE'] as const
const BASE_ID = 'actions'

const TAB_LABELS: Record<(typeof TAB_IDS)[number], string> = {
  proposed: 'На согласование',
  active: 'В работе',
  closed: 'Закрытые',
  all: 'Все',
}

/** UX-HR-4 / FR-ACT-10: список действий. Вкладка, фильтры и страница — в URL. */
export function ActionsPage() {
  const { has, me } = useAuth()
  const navigate = useNavigate()
  const { params, update } = useUrlState()

  const tab = enumParam(params, 'tab', TAB_IDS, 'all')
  const type = enumParam(params, 'type', TYPE_IDS)
  const status = enumParam(params, 'status', STATUS_IDS)
  const employeeId = params.get('employeeId') ?? ''
  const responsibleId = params.get('responsibleId') ?? ''
  const mine = params.get('mine') === '1'
  const page = intParam(params, 'page', 0)
  const size = intParam(params, 'size', 25)

  const request = useMemo(
    () => ({
      tab: tab === 'all' ? undefined : tab,
      type: type || undefined,
      status: status || undefined,
      employeeId: employeeId || undefined,
      responsibleId: responsibleId || undefined,
      mine: mine ? 'true' : undefined,
      page,
      size,
    }),
    [tab, type, status, employeeId, responsibleId, mine, page, size],
  )

  const actions = useActions(request)
  const employees = useEmployees({ size: 100, status: 'ACTIVE' }, has('employee.read'))
  const budgets = useBudgets(has('budget.read'))

  const employeeOptions = useMemo(() => employees.data?.items ?? [], [employees.data])
  const rows = actions.data?.items ?? []
  const total = actions.data?.total ?? 0
  const currency = me?.organization.currency ?? 'KGS'
  const salaryVisible = has('salary.read')
  const unavailable = actions.isError && actions.error instanceof ApiError && actions.error.status === 404

  const budgetTotals = useMemo(() => {
    const list = budgets.data ?? []
    return list.reduce(
      (acc, budget) => ({
        limit: acc.limit + Number(budget.limit ?? 0),
        reserved: acc.reserved + Number(budget.reserved ?? 0),
        spent: acc.spent + Number(budget.spent ?? 0),
        remaining: acc.remaining + Number(budget.remaining ?? 0),
        currency: budget.currency || acc.currency,
      }),
      { limit: 0, reserved: 0, spent: 0, remaining: 0, currency },
    )
  }, [budgets.data, currency])

  const hasFilters = Boolean(type || status || employeeId || responsibleId || mine)
  const ids = tabIds(BASE_ID, tab)
  const tabs = TAB_IDS.map((id) => ({ id, label: TAB_LABELS[id] }))

  const resetFilters = () =>
    update({ type: null, status: null, employeeId: null, responsibleId: null, mine: null, page: null })

  return (
    <div className={styles.page}>
      <PageHeader
        title="Действия"
        subtitle="Меры удержания и поощрения: согласование, сроки и результат. Решение принимает человек, бюджет — ограничение процесса."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Действия' }]}
        badge={
          <Badge tone="outline">
            {total ? `${total} ${plural(total, 'действие', 'действия', 'действий')}` : 'Нет действий'}
          </Badge>
        }
        actions={
          has('action.propose') ? (
            <LinkButton to="/actions/new" size="sm">
              Предложить действие
            </LinkButton>
          ) : null
        }
      />

      {has('budget.read') ? (
        budgets.isError ? null : budgets.isLoading ? (
          <Card title="Бюджет мотивации">
            <TableSkeleton rows={1} />
          </Card>
        ) : (budgets.data ?? []).length > 0 ? (
          <Card
            title="Бюджет мотивации"
            actions={
              <Link to="/system/budget" className="ks-xs">
                Подробнее
              </Link>
            }
          >
            <div className={styles.budgetRow}>
              <Stat label="Лимит" value={money(budgetTotals.limit, budgetTotals.currency)} hint="На выбранные периоды" />
              <Stat label="Зарезервировано" value={money(budgetTotals.reserved, budgetTotals.currency)} hint="Утверждённые премии" />
              <Stat label="Израсходовано" value={money(budgetTotals.spent, budgetTotals.currency)} hint="Выполненные премии" />
              <Stat
                label="Остаток"
                value={money(budgetTotals.remaining, budgetTotals.currency)}
                tone={budgetTotals.remaining < 0 ? 'danger' : 'ok'}
                hint={budgetTotals.remaining < 0 ? 'Превышение: утверждено сверх бюджета' : 'Доступно к утверждению'}
              />
            </div>
            <Progress
              value={Math.max(0, budgetTotals.reserved + budgetTotals.spent)}
              max={budgetTotals.limit || 1}
              label="Использование бюджета"
              valueText={`${money(budgetTotals.reserved + budgetTotals.spent, budgetTotals.currency)} из ${money(
                budgetTotals.limit,
                budgetTotals.currency,
              )}`}
              tone={budgetTotals.remaining < 0 ? 'danger' : budgetTotals.limit > 0 ? 'brand' : 'warn'}
            />
          </Card>
        ) : (
          <Card title="Бюджет мотивации">
            <p className="ks-xs">
              Бюджет на период не задан. Премии утверждать нельзя, пока владелец не задаст лимит.
            </p>
            {has('budget.manage') ? (
              <div style={{ marginTop: 10 }}>
                <LinkButton to="/system/budget" size="sm" variant="outline">
                  Задать бюджет
                </LinkButton>
              </div>
            ) : null}
          </Card>
        )
      ) : null}

      <Card tight>
        <div className={styles.toolbar}>
          <Tabs
            tabs={tabs}
            active={tab}
            onChange={(next) => update({ tab: next === 'all' ? null : next, page: null })}
            baseId={BASE_ID}
            label="Вкладки действий"
          />
        </div>

        <div className={styles.filters}>
          <label className={styles.control}>
            <span className="ks-visually-hidden">Тип</span>
            <select
              className="ks-select"
              value={type}
              aria-label="Фильтр по типу"
              onChange={(event) => update({ type: event.target.value || null }, { resetPage: true })}
            >
              <option value="">Все типы</option>
              {TYPE_IDS.map((code) => (
                <option key={code} value={code}>
                  {meta(ACTION_TYPES, code).label}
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
              {STATUS_IDS.map((code) => (
                <option key={code} value={code}>
                  {meta(ACTION_STATUSES, code).label}
                </option>
              ))}
            </select>
          </label>

          <label className={styles.control}>
            <span className="ks-visually-hidden">Сотрудник</span>
            <select
              className="ks-select"
              value={employeeId}
              aria-label="Фильтр по сотруднику"
              onChange={(event) => update({ employeeId: event.target.value || null }, { resetPage: true })}
            >
              <option value="">Все сотрудники</option>
              {employeeOptions.map((employee) => (
                <option key={employee.id} value={employee.id}>
                  {employee.fullName}
                </option>
              ))}
            </select>
          </label>

          <label className={styles.control}>
            <span className="ks-visually-hidden">Ответственный</span>
            <select
              className="ks-select"
              value={responsibleId}
              aria-label="Фильтр по ответственному"
              onChange={(event) => update({ responsibleId: event.target.value || null }, { resetPage: true })}
            >
              <option value="">Любой ответственный</option>
              {employeeOptions.map((employee) => (
                <option key={employee.id} value={employee.id}>
                  {employee.fullName}
                </option>
              ))}
            </select>
          </label>

          <Segmented
            label="Мои предложения"
            items={[
              { id: 'all', label: 'Все' },
              { id: 'mine', label: 'Мои' },
            ]}
            value={mine ? 'mine' : 'all'}
            onChange={(value) => update({ mine: value === 'mine' ? '1' : null }, { resetPage: true })}
          />

          {hasFilters ? (
            <Button variant="ghost" size="sm" onClick={resetFilters}>
              Сбросить фильтры
            </Button>
          ) : null}
        </div>

        <div role="tabpanel" id={ids.panel} aria-labelledby={ids.tab} tabIndex={0}>
          {actions.isLoading ? (
          <TableSkeleton rows={8} />
        ) : unavailable ? (
          <EmptyState
            icon="✓"
            title="Раздел в разработке"
            description="Сервер пока не отдаёт список действий. Как только модуль будет включён, здесь появятся предложения, сроки и суммы — без демонстрационных данных."
            action={
              <LinkButton to="/" variant="outline" size="sm">
                Вернуться в «Мою очередь»
              </LinkButton>
            }
          />
        ) : actions.isError ? (
          <ErrorState
            title="Не удалось загрузить действия"
            message={errorText(actions.error)}
            onRetry={() => void actions.refetch()}
          />
        ) : rows.length === 0 ? (
          hasFilters ? (
            <EmptyState
              icon="⌕"
              title="Ничего не найдено"
              description="Под выбранные условия действий нет. Измените фильтры или сбросите их."
              action={
                <Button variant="outline" size="sm" onClick={resetFilters}>
                  Сбросить фильтры
                </Button>
              }
            />
          ) : (
            <EmptyState
              icon="✓"
              title={tab === 'proposed' ? 'Нет предложений на согласовании' : 'Действий пока нет'}
              description={
                tab === 'proposed'
                  ? 'Когда руководители предложат меры или премии, они появятся здесь.'
                  : 'Действия появляются из рекомендаций в карточке сотрудника. Начните с радара рисков.'
              }
              action={
                has('risk.read') ? (
                  <LinkButton to="/risk" variant="outline" size="sm">
                    Открыть радар рисков
                  </LinkButton>
                ) : null
              }
            />
          )
        ) : (
          <div className="ks-table-wrap">
            <table className="ks-table ks-table--tight" aria-label="Список действий">
              <caption className="ks-visually-hidden">
                Действия: {rows.length} {plural(rows.length, 'запись', 'записи', 'записей')}, страница {page + 1}
              </caption>
              <thead>
                <tr>
                  <th scope="col">Сотрудник</th>
                  <th scope="col">Действие</th>
                  <th scope="col">Тип</th>
                  <th scope="col">Уровень</th>
                  {salaryVisible ? (
                    <th scope="col" className="ks-table__num">
                      Сумма
                    </th>
                  ) : null}
                  <th scope="col">Статус</th>
                  <th scope="col">Срок</th>
                  <th scope="col">Автор</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((action) => (
                  <ActionRow
                    key={action.id}
                    action={action}
                    salaryVisible={salaryVisible}
                    currency={currency}
                    onOpen={() => navigate(`/actions/${action.id}`)}
                  />
                ))}
              </tbody>
            </table>
          </div>
        )}
        </div>

        {!actions.isLoading && !actions.isError && !unavailable && rows.length > 0 ? (
          <Pagination
            page={page}
            size={size}
            total={total}
            onPageChange={(next) => update({ page: next === 0 ? null : next })}
            onSizeChange={(next) => update({ size: next, page: null })}
          />
        ) : null}
      </Card>

      {!salaryVisible ? (
        <p className="ks-xs">
          Суммы премий видны владельцу и HR. Руководитель предлагает уровень поощрения — сумму рассчитывает сервер.
        </p>
      ) : null}
    </div>
  )
}

function ActionRow({
  action,
  salaryVisible,
  currency,
  onOpen,
}: {
  action: HrActionDto
  salaryVisible: boolean
  currency: string
  onOpen: () => void
}) {
  const overdue = action.overdue || (action.status === 'APPROVED' && isOverdue(action.dueDate))
  return (
    <tr className={styles.row} onClick={onOpen}>
      <td>
        <Link
          to={`/people/${action.employeeId}?tab=actions`}
          className={styles.employee}
          onClick={(event) => event.stopPropagation()}
        >
          {action.employeeName ?? 'Сотрудник'}
        </Link>
      </td>
      <td>
        <div className={styles.actionCell}>
          <Link to={`/actions/${action.id}`} onClick={(event) => event.stopPropagation()}>
            {action.title}
          </Link>
          {action.measureTypeTitle ? <span className={styles.actionMeta}>{action.measureTypeTitle}</span> : null}
        </div>
      </td>
      <td>
        <EnumBadge dictionary={ACTION_TYPES} code={action.type} />
      </td>
      <td className={styles.nowrap}>{action.rewardLevel ? meta(REWARD_LEVELS, action.rewardLevel).label : '—'}</td>
      {salaryVisible ? (
        <td className="ks-table__num ks-nums">
          {action.amount ? money(action.amount, action.currency ?? currency) : '—'}
          {action.overBudget ? (
            <Badge tone="warn" title="Утверждено сверх бюджета">
              сверх бюджета
            </Badge>
          ) : null}
        </td>
      ) : null}
      <td>
        <span className="ks-row" style={{ gap: 6 }}>
          <EnumBadge dictionary={ACTION_STATUSES} code={action.status} />
          {action.selfApproved ? (
            <Badge tone="outline" title="Владелец утвердил своё предложение">
              самоутверждение
            </Badge>
          ) : null}
        </span>
      </td>
      <td className="ks-nums">
        <span className={overdue ? styles.overdue : undefined}>
          {action.dueDate ? formatDateRu(action.dueDate, 'd MMM yyyy') : '—'}
        </span>
        {overdue ? (
          <Badge tone="danger" title="Срок истёк">
            просрочено
          </Badge>
        ) : null}
      </td>
      <td>{action.proposedByName ?? '—'}</td>
    </tr>
  )
}

function isOverdue(dueDate: string | null | undefined): boolean {
  if (!dueDate) return false
  const date = new Date(dueDate)
  if (Number.isNaN(date.getTime())) return false
  return date.getTime() < new Date(new Date().toDateString()).getTime()
}
