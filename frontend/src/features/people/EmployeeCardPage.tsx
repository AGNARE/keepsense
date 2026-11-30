import { Link, useParams } from 'react-router-dom'
import type { ReactNode } from 'react'
import { ApiError } from '@/api/client'
import { Can, useAuth } from '@/app/auth'
import {
  useActions,
  useDepartments,
  useEmployee,
  useEmployeeRecommendation,
  useEmployeeTasks,
  useOneOnOnes,
  useRatings,
  useRiskCard,
  useSignals,
} from '@/api/hooks'
import {
  AiBadge,
  Badge,
  Card,
  EmptyState,
  ErrorState,
  LinkButton,
  PageHeader,
  Skeleton,
  Tabs,
  tabIds,
} from '@/design/ui'
import {
  ACTION_STATUSES,
  ACTION_TYPES,
  EMPLOYEE_STATUSES,
  FEATURES,
  GRADES,
  ONE_ON_ONE_STATUSES,
  RISK_LEVELS,
  SEGMENTS,
  TASK_STATUSES,
  PRIORITIES,
  formatDate,
  meta,
  money,
  number,
} from '@/shared/enums'
import { errorText, isForbidden } from '@/shared/errors'
import { formatDateRu, monthLabel, monthOptions, monthPeriod } from '@/shared/dates'
import { enumParam, useUrlState } from '@/shared/url'
import { SignalTiles, SignalsSkeleton } from './SignalTiles'
import styles from './EmployeeCardPage.module.css'

const TAB_IDS = ['overview', 'signals', 'tasks', 'actions', 'oneonones', 'ratings'] as const
type TabId = (typeof TAB_IDS)[number]
const BASE_ID = 'employee-card'

/** UX-EM-2: карточка 360. Вкладка — в URL (`?tab=`), данные — из API по правам. */
export function EmployeeCardPage() {
  const { id } = useParams<{ id: string }>()
  const { has, me } = useAuth()
  const { params, update } = useUrlState()

  const employee = useEmployee(id)
  const departments = useDepartments()
  const signals = useSignals(has('risk.read') ? id : undefined)
  const risk = useRiskCard(has('risk.read') ? id : undefined)
  const recommendation = useEmployeeRecommendation(has('reco.read') ? id : undefined)

  const canSignals = has('risk.read')
  const canTasks = has('task.read')
  const canActions = has('action.read')
  const canOneOnOnes = has('oneonone.read') || has('oneonone.manage')
  const canRatings = has('rating.write') || has('risk.read')

  const tabs = [
    { id: 'overview', label: 'Обзор' },
    ...(canSignals ? [{ id: 'signals', label: 'Сигналы' }] : []),
    ...(canTasks ? [{ id: 'tasks', label: 'Задачи' }] : []),
    ...(canActions ? [{ id: 'actions', label: 'Действия' }] : []),
    ...(canOneOnOnes ? [{ id: 'oneonones', label: '1:1' }] : []),
    ...(canRatings ? [{ id: 'ratings', label: 'Оценки/KPI' }] : []),
  ]

  const requested = enumParam(params, 'tab', TAB_IDS, 'overview')
  const active: TabId = tabs.some((tab) => tab.id === requested) ? requested : 'overview'
  const ids = tabIds(BASE_ID, active)

  const setTab = (tab: string) => update({ tab: tab === 'overview' ? null : tab })

  if (employee.isLoading) {
    return (
      <div className="ks-col" style={{ gap: 16 }} aria-busy>
        <Skeleton height={28} width={320} />
        <Skeleton height={16} width={480} />
        <Skeleton height={220} />
      </div>
    )
  }

  if (employee.isError) {
    const notFound = employee.error instanceof ApiError && employee.error.status === 404
    return (
      <div className="ks-col" style={{ gap: 16 }}>
        {notFound ? (
          <EmptyState
            icon="⌕"
            title="Сотрудник не найден"
            description="Возможно, ссылка устарела или сотрудник удалён. Вернитесь к списку людей."
            action={<LinkButton to="/people">К списку людей</LinkButton>}
          />
        ) : (
          <ErrorState
            title="Не удалось открыть карточку"
            message={isForbidden(employee.error) ? 'Сотрудник вне вашей области видимости.' : errorText(employee.error)}
            onRetry={() => void employee.refetch()}
          />
        )}
      </div>
    )
  }

  const person = employee.data
  if (!person) return null

  const departmentName =
    (departments.data ?? []).find((item) => item.id === person.departmentId)?.name ??
    person.departmentName ??
    'Подразделение не указано'

  const level = risk.data ? meta(RISK_LEVELS, risk.data.level) : null

  return (
    <div className={styles.page}>
      <PageHeader
        title={person.fullName}
        subtitle={
          <span className="ks-row" style={{ gap: 8, flexWrap: 'wrap' }}>
            {person.position ?? 'Должность не указана'} · {departmentName}
          </span>
        }
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Люди', to: '/people' }, { label: person.fullName }]}
        badge={
          <span className="ks-wrap">
            <Badge>{meta(GRADES, person.grade).label}</Badge>
            <Badge tone={meta(EMPLOYEE_STATUSES, person.status).tone}>{meta(EMPLOYEE_STATUSES, person.status).label}</Badge>
            {level ? <Badge tone={level.tone}>{level.label}</Badge> : null}
          </span>
        }
        actions={
          <>
            <Can permission="action.propose">
              <LinkButton to={`/actions/new?employee=${person.id}`} size="sm">
                Предложить действие
              </LinkButton>
            </Can>
            <Can permission="oneonone.manage">
              <LinkButton to={`/one-on-ones?employee=${person.id}`} variant="outline" size="sm">
                Назначить 1:1
              </LinkButton>
            </Can>
          </>
        }
      />

      <Tabs tabs={tabs} active={active} onChange={setTab} baseId={BASE_ID} label="Разделы карточки сотрудника" />

      <div role="tabpanel" id={ids.panel} aria-labelledby={ids.tab} tabIndex={0} className={styles.panel}>
        {active === 'overview' ? (
          <div className={styles.overview}>
            <Card title="Профиль">
              <dl className={styles.profile}>
                <ProfileRow label="Почта" value={person.email ?? '—'} />
                <ProfileRow label="Подразделение" value={departmentName} />
                <ProfileRow label="Должность" value={person.position ?? '—'} />
                <ProfileRow label="Грейд" value={meta(GRADES, person.grade).label} />
                <ProfileRow
                  label="Руководитель"
                  value={
                    person.managerId && person.managerName ? (
                      <Link to={`/people/${person.managerId}`}>{person.managerName}</Link>
                    ) : (
                      '—'
                    )
                  }
                />
                <ProfileRow
                  label="Дата приёма"
                  value={
                    <span>
                      {formatDateRu(person.hireDate, 'd MMM yyyy')}
                      {person.tenureMonths ? <span className="ks-xs"> · {tenureLabel(person.tenureMonths)}</span> : null}
                    </span>
                  }
                />
                <ProfileRow
                  label="Статус"
                  value={
                    <Badge tone={meta(EMPLOYEE_STATUSES, person.status).tone}>
                      {meta(EMPLOYEE_STATUSES, person.status).label}
                    </Badge>
                  }
                />
                {has('salary.read') ? (
                  <ProfileRow
                    label="Оклад"
                    value={
                      <span>
                        {person.salary ? money(person.salary, me?.organization.currency) : '—'}
                        <span className="ks-xs" style={{ display: 'block' }}>
                          Просмотр оклада фиксируется в журнале аудита.
                        </span>
                      </span>
                    }
                  />
                ) : null}
              </dl>
            </Card>

            <div className="ks-col" style={{ gap: 14 }}>
              <Can permission="reco.read">
                <Card
                  title={
                    <span className="ks-row" style={{ gap: 8 }}>
                      Рекомендация <AiBadge />
                    </span>
                  }
                  actions={
                    recommendation.data ? (
                      <Badge tone={meta(SEGMENTS, recommendation.data.segment).tone}>
                        {meta(SEGMENTS, recommendation.data.segment).label}
                      </Badge>
                    ) : null
                  }
                >
                  {recommendation.isLoading ? (
                    <div className="ks-col" style={{ gap: 8 }} aria-busy>
                      <Skeleton height={14} />
                      <Skeleton height={14} width="80%" />
                    </div>
                  ) : recommendation.isError ? (
                    <p className="ks-xs">
                      Рекомендация не рассчитана: {errorText(recommendation.error)}. Она появится после ближайшего
                      пересчёта риска.
                    </p>
                  ) : recommendation.data ? (
                    <div className="ks-col" style={{ gap: 10 }}>
                      {recommendation.data.title ? (
                        <strong style={{ fontSize: 13.5 }}>{recommendation.data.title}</strong>
                      ) : null}
                      <p className="ks-sm">{recommendation.data.text}</p>
                      {recommendation.data.suggestedActions.length ? (
                        <div className="ks-wrap">
                          {recommendation.data.suggestedActions.map((action) => (
                            <Badge key={action} tone="outline">
                              {action}
                            </Badge>
                          ))}
                        </div>
                      ) : null}
                      <span className="ks-xs">
                        Основание — сигналы и KPI. Решение всегда принимает человек.
                      </span>
                    </div>
                  ) : (
                    <p className="ks-xs">Рекомендация появится после расчёта риска.</p>
                  )}
                </Card>
              </Can>

              {canSignals ? (
                <Card title="Уровень внимания">
                  {risk.isLoading ? (
                    <Skeleton height={64} />
                  ) : risk.isError ? (
                    <p className="ks-xs">
                      Оценка ещё не рассчитана. Пересчёт запускается ночью и после изменений в задачах и часах.
                    </p>
                  ) : risk.data ? (
                    <div className="ks-col" style={{ gap: 8 }}>
                      <div className="ks-row" style={{ justifyContent: 'space-between' }}>
                        <span className="ks-hero ks-nums" style={{ fontSize: 28 }}>
                          {risk.data.score === null ? '—' : number(risk.data.score, 0)}
                        </span>
                        <span className="ks-wrap">
                          <Badge tone={meta(RISK_LEVELS, risk.data.level).tone}>
                            {meta(RISK_LEVELS, risk.data.level).label}
                          </Badge>
                          {risk.data.source === 'FALLBACK' ? (
                            <Badge tone="warn" title="ML недоступен, применены правила">
                              упрощённый расчёт
                            </Badge>
                          ) : null}
                        </span>
                      </div>
                      {risk.data.factors?.length ? (
                        <span className="ks-xs">
                          Главный фактор: {meta(FEATURES, risk.data.factors[0]?.feature ?? '').label}
                        </span>
                      ) : null}
                      <span className="ks-xs">
                        Покрытие данных — {risk.data.coverage} из {Object.keys(FEATURES).length} признаков.{' '}
                        <Link to={`/people/${person.id}?tab=signals`}>Открыть сигналы</Link>
                      </span>
                    </div>
                  ) : null}
                </Card>
              ) : null}

              <Card title="Что дальше">
                <ul className={styles.nextSteps}>
                  {canSignals ? (
                    <li>
                      <Link to={`/people/${person.id}?tab=signals`}>Посмотреть сигналы и покрытие</Link>
                      <span className="ks-xs">7 признаков, объяснение и чего не хватает для оценки</span>
                    </li>
                  ) : null}
                  {canTasks ? (
                    <li>
                      <Link to={`/people/${person.id}?tab=tasks`}>Задачи сотрудника</Link>
                      <span className="ks-xs">Нагрузка и сроки — источник признаков</span>
                    </li>
                  ) : null}
                  {canOneOnOnes ? (
                    <li>
                      <Link to={`/people/${person.id}?tab=oneonones`}>Встречи 1:1</Link>
                      <span className="ks-xs">Пропущенные встречи влияют на оценку</span>
                    </li>
                  ) : null}
                  {canActions ? (
                    <li>
                      <Link to={`/people/${person.id}?tab=actions`}>Действия по сотруднику</Link>
                      <span className="ks-xs">Меры удержания и поощрения, их статус и результат</span>
                    </li>
                  ) : null}
                </ul>
              </Card>
            </div>
          </div>
        ) : null}

        {active === 'signals' ? (
          signals.isLoading ? (
            <SignalsSkeleton />
          ) : signals.isError ? (
            <ErrorState
              title="Не удалось загрузить сигналы"
              message={errorText(signals.error)}
              onRetry={() => void signals.refetch()}
            />
          ) : signals.data ? (
            <SignalTiles signal={signals.data} />
          ) : null
        ) : null}

        {active === 'tasks' ? <EmployeeTasksTab employeeId={person.id} /> : null}
        {active === 'actions' ? <EmployeeActionsTab employeeId={person.id} /> : null}
        {active === 'oneonones' ? <EmployeeOneOnOnesTab employeeId={person.id} /> : null}
        {active === 'ratings' ? <EmployeeRatingsTab employeeId={person.id} /> : null}
      </div>
    </div>
  )
}

function EmployeeTasksTab({ employeeId }: { employeeId: string }) {
  const tasks = useEmployeeTasks(employeeId, { size: 50 })
  const unavailable = tasks.isError && tasks.error instanceof ApiError && tasks.error.status === 404

  if (tasks.isLoading) return <Skeleton height={200} />
  if (unavailable) {
    return (
      <EmptyState
        icon="☑"
        title="Список задач пока недоступен"
        description="Задачи сотрудника появятся, когда модуль проектов отдаст выборку по исполнителю."
        action={<LinkButton to="/projects" variant="outline">Открыть проекты</LinkButton>}
      />
    )
  }
  if (tasks.isError) {
    return <ErrorState title="Не удалось загрузить задачи" message={errorText(tasks.error)} onRetry={() => void tasks.refetch()} />
  }
  if (!tasks.data?.items.length) {
    return (
      <EmptyState
        icon="☑"
        title="Задач нет"
        description="У сотрудника нет активных или завершённых задач в проектах — нагрузка не учитывается."
      />
    )
  }
  return (
    <Card title={`Задачи · ${tasks.data.total}`} tight>
      <div className="ks-table-wrap">
        <table className="ks-table ks-table--compact" aria-label="Задачи сотрудника">
          <thead>
            <tr>
              <th scope="col">Задача</th>
              <th scope="col">Проект</th>
              <th scope="col">Статус</th>
              <th scope="col">Приоритет</th>
              <th scope="col">Срок</th>
            </tr>
          </thead>
          <tbody>
            {tasks.data.items.map((task) => (
              <tr key={task.id}>
                <td>
                  <Link to={`/projects/${task.projectId}/tasks/${task.id}`}>{task.title}</Link>
                </td>
                <td>{task.projectName ?? '—'}</td>
                <td>
                  <Badge tone={meta(TASK_STATUSES, task.status).tone}>{meta(TASK_STATUSES, task.status).label}</Badge>
                </td>
                <td>{meta(PRIORITIES, task.priority).label}</td>
                <td className="ks-nums">
                  {formatDateRu(task.dueDate, 'd MMM yyyy')}
                  {task.overdue ? (
                    <Badge tone="danger" title="Срок истёк">
                      просрочено
                    </Badge>
                  ) : null}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Card>
  )
}

function EmployeeActionsTab({ employeeId }: { employeeId: string }) {
  const { has } = useAuth()
  const actions = useActions({ employeeId, size: 50 })

  if (actions.isLoading) return <Skeleton height={200} />
  if (actions.isError) {
    return <ErrorState title="Не удалось загрузить действия" message={errorText(actions.error)} onRetry={() => void actions.refetch()} />
  }
  if (!actions.data?.items.length) {
    return (
      <EmptyState
        icon="✓"
        title="Действий нет"
        description="По сотруднику ещё не предлагали меры удержания или поощрения."
        action={
          <Can permission="action.propose">
            <LinkButton to={`/actions/new?employee=${employeeId}`} variant="outline">
              Предложить действие
            </LinkButton>
          </Can>
        }
      />
    )
  }
  return (
    <Card title={`Действия · ${actions.data.total}`} tight>
      <div className="ks-table-wrap">
        <table className="ks-table ks-table--compact" aria-label="Действия по сотруднику">
          <thead>
            <tr>
              <th scope="col">Действие</th>
              <th scope="col">Тип</th>
              <th scope="col">Статус</th>
              <th scope="col">Срок</th>
              {has('salary.read') ? (
                <th scope="col" className="ks-table__num">
                  Сумма
                </th>
              ) : null}
            </tr>
          </thead>
          <tbody>
            {actions.data.items.map((action) => (
              <tr key={action.id}>
                <td>
                  <Link to={`/actions/${action.id}`}>{action.title}</Link>
                </td>
                <td>{meta(ACTION_TYPES, action.type).label}</td>
                <td>
                  <Badge tone={meta(ACTION_STATUSES, action.status).tone}>{meta(ACTION_STATUSES, action.status).label}</Badge>
                </td>
                <td className="ks-nums">{formatDate(action.dueDate)}</td>
                {has('salary.read') ? (
                  <td className="ks-table__num ks-nums">{action.amount ? money(action.amount, 'KGS') : '—'}</td>
                ) : null}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Card>
  )
}

function EmployeeOneOnOnesTab({ employeeId }: { employeeId: string }) {
  const meetings = useOneOnOnes({ employeeId, size: 50 })

  if (meetings.isLoading) return <Skeleton height={200} />
  if (meetings.isError) {
    return <ErrorState title="Не удалось загрузить встречи" message={errorText(meetings.error)} onRetry={() => void meetings.refetch()} />
  }
  if (!meetings.data?.items.length) {
    return (
      <EmptyState
        icon="⇄"
        title="Встреч 1:1 не было"
        description="Если встреч меньше двух, признак «пропущенные 1:1» не рассчитывается."
        action={
          <Can permission="oneonone.manage">
            <LinkButton to={`/one-on-ones?employee=${employeeId}`} variant="outline">
              Назначить встречу
            </LinkButton>
          </Can>
        }
      />
    )
  }
  return (
    <Card title={`Встречи 1:1 · ${meetings.data.total}`} tight>
      <div className="ks-table-wrap">
        <table className="ks-table ks-table--compact" aria-label="Встречи 1:1 сотрудника">
          <thead>
            <tr>
              <th scope="col">Дата и время</th>
              <th scope="col">Тема</th>
              <th scope="col">Статус</th>
            </tr>
          </thead>
          <tbody>
            {meetings.data.items.map((meeting) => (
              <tr key={meeting.id}>
                <td className="ks-nums">
                  <Link to={`/one-on-ones?highlight=${meeting.id}`}>{formatDate(meeting.scheduledAt, true)}</Link>
                </td>
                <td>{meeting.topic ?? '—'}</td>
                <td>
                  <Badge tone={meta(ONE_ON_ONE_STATUSES, meeting.status).tone}>
                    {meta(ONE_ON_ONE_STATUSES, meeting.status).label}
                  </Badge>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Card>
  )
}

function EmployeeRatingsTab({ employeeId }: { employeeId: string }) {
  const { has } = useAuth()
  const { params, update } = useUrlState()
  const period = /^\d{4}-\d{2}$/.test(params.get('period') ?? '') ? (params.get('period') as string) : monthPeriod()
  const canRate = has('rating.write')
  const signals = useSignals(has('risk.read') ? employeeId : undefined)
  const ratings = useRatings(period, canRate)
  const rating = ratings.data?.find((item) => item.employeeId === employeeId)

  const kpi = signals.data?.features.kpi_score
  const kpiMeasured = signals.data?.measured.kpi_score ?? false

  return (
    <div className={styles.ratingsGrid}>
      <Card title="KPI за последний полный месяц">
        {signals.isLoading ? (
          <Skeleton height={60} />
        ) : has('risk.read') && signals.data ? (
          <div className="ks-col" style={{ gap: 6 }}>
            <div className="ks-row" style={{ justifyContent: 'space-between' }}>
              <span className="ks-hero ks-nums" style={{ fontSize: 30 }}>
                {kpi === undefined ? '—' : number(kpi, 0)}
              </span>
              <Badge tone={kpiMeasured ? 'ok' : 'neutral'}>{kpiMeasured ? 'по факту' : 'нет данных'}</Badge>
            </div>
            <span className="ks-xs">
              KPI 0–100: сроки 50 %, переоткрытия 20 %, оценка руководителя 30 %.{' '}
              {kpiMeasured ? 'Оценка руководителя учтена.' : 'Оценка руководителя не учтена — веса пересчитаны.'}
            </span>
          </div>
        ) : (
          <p className="ks-xs">KPI рассчитывается для ролей с доступом к сигналам.</p>
        )}
      </Card>

      <Card
        title="Оценка руководителя"
        actions={
          canRate ? (
            <select
              className="ks-select"
              style={{ width: 180, minHeight: 32 }}
              value={period}
              aria-label="Период оценки"
              onChange={(event) => update({ period: event.target.value })}
            >
              {monthOptions().map((value) => (
                <option key={value} value={value}>
                  {monthLabel(value)}
                </option>
              ))}
            </select>
          ) : (
            <span className="ks-xs">{monthLabel(period)}</span>
          )
        }
      >
        {!canRate ? (
          <p className="ks-xs">
            Оценку выставляет руководитель сотрудника раз в месяц. HR видит KPI, но не редактирует оценку — так
            сохраняется единый источник оценки.
          </p>
        ) : ratings.isLoading ? (
          <Skeleton height={60} />
        ) : ratings.isError ? (
          <p className="ks-xs">Оценки недоступны: {errorText(ratings.error)}.</p>
        ) : rating ? (
          <div className="ks-col" style={{ gap: 8 }}>
            <div className="ks-row" style={{ gap: 10 }}>
              <span className="ks-hero ks-nums" style={{ fontSize: 26 }}>
                {rating.rating ?? '—'}
              </span>
              <span className="ks-xs">из 5</span>
              {!rating.rating ? <Badge tone="warn">оценки нет</Badge> : null}
            </div>
            <p className="ks-sm">{rating.comment ?? 'Комментария нет.'}</p>
            <Link to="/ratings" className="ks-xs">
              Оценить команду за месяц
            </Link>
          </div>
        ) : (
          <EmptyState
            icon="★"
            title="Оценки за этот месяц нет"
            description="Без оценки руководителя KPI считается по срокам и переоткрытиям, веса пересчитываются."
            action={<LinkButton to="/ratings" variant="outline" size="sm">Перейти к оценке команды</LinkButton>}
          />
        )}
      </Card>
    </div>
  )
}

function ProfileRow({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className={styles.profileRow}>
      <dt>{label}</dt>
      <dd>{value}</dd>
    </div>
  )
}

function tenureLabel(months: number): string {
  if (months < 12) return `${months} мес.`
  const years = Math.floor(months / 12)
  const rest = months % 12
  return rest ? `${years} г. ${rest} мес.` : `${years} г.`
}
