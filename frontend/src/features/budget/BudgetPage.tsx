import { useMemo, useState } from 'react'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { ApiError } from '@/api/client'
import { useAuth } from '@/app/auth'
import { useBudgets, useCreateBudget, useDepartments, useUpdateBudget } from '@/api/hooks'
import type { BudgetDto, BudgetInput } from '@/api/types'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  LinkButton,
  Modal,
  Progress,
  Skeleton,
  Stat,
  useToast,
} from '@/design/ui'
import { money, plural } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import { formatRangeRu, todayIso } from '@/shared/dates'
import styles from './BudgetPage.module.css'

const budgetSchema = z
  .object({
    departmentId: z.string(),
    periodStart: z.string().min(1, 'Укажите начало периода'),
    periodEnd: z.string().min(1, 'Укажите конец периода'),
    amount: z
      .string()
      .trim()
      .refine((value) => value !== '' && !Number.isNaN(Number(value)) && Number(value) >= 0, 'Сумма — неотрицательное число'),
  })
  .refine((value) => !value.periodStart || !value.periodEnd || value.periodEnd >= value.periodStart, {
    path: ['periodEnd'],
    message: 'Конец периода не может быть раньше начала',
  })

type BudgetForm = z.infer<typeof budgetSchema>

/** Стабильная пустая ссылка: useMemo по строкам не должен пересчитываться каждый рендер. */
const EMPTY_BUDGETS: BudgetDto[] = []

function limitOf(budget: BudgetDto): number {
  return Number(budget.limit ?? 0)
}

/** UX-OW-2 / FR-BUD-1…4: бюджеты по периодам и подразделениям, остатки и прогресс. */
export function BudgetPage() {
  const { has, me } = useAuth()
  const toast = useToast()
  const budgets = useBudgets(has('budget.read'))
  const departments = useDepartments()
  const create = useCreateBudget()
  const update = useUpdateBudget()

  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<BudgetDto | null>(null)
  const [submitError, setSubmitError] = useState<string | null>(null)

  const canManage = has('budget.manage')
  const currency = me?.organization.currency ?? 'KGS'
  const rows = budgets.data ?? EMPTY_BUDGETS
  const unavailable = budgets.isError && budgets.error instanceof ApiError && budgets.error.status === 404

  const departmentNames = useMemo(
    () => new Map((departments.data ?? []).map((item) => [item.id, item.name])),
    [departments.data],
  )

  const totals = useMemo(
    () =>
      rows.reduce(
        (acc, budget) => ({
          limit: acc.limit + limitOf(budget),
          reserved: acc.reserved + Number(budget.reserved ?? 0),
          spent: acc.spent + Number(budget.spent ?? 0),
          remaining: acc.remaining + Number(budget.remaining ?? 0),
        }),
        { limit: 0, reserved: 0, spent: 0, remaining: 0 },
      ),
    [rows],
  )

  const openCreate = () => {
    setEditing(null)
    setSubmitError(null)
    setOpen(true)
  }

  const openEdit = (budget: BudgetDto) => {
    setEditing(budget)
    setSubmitError(null)
    setOpen(true)
  }

  return (
    <div className={styles.page}>
      {/* /system/budget живёт внутри SystemLayout: заголовок раздела уже есть, здесь — подзаголовок вкладки. */}
      <div className={styles.head}>
        <div className="ks-col" style={{ gap: 4, minWidth: 0 }}>
          <div className="ks-row" style={{ gap: 10, flexWrap: 'wrap' }}>
            <h2 className="ks-h1">Бюджет мотивации</h2>
            <Badge tone="outline">
              {rows.length ? `${rows.length} ${plural(rows.length, 'бюджет', 'бюджета', 'бюджетов')}` : 'Нет бюджетов'}
            </Badge>
          </div>
          <p className="ks-sm ks-muted">
            {canManage
              ? 'Лимит на период и подразделение. Утверждённые премии резервируют сумму, выполненные — расходуют. Остаток не может уйти в минус без явного решения владельца.'
              : 'Бюджеты по периодам и подразделениям: лимит, резерв, расход и остаток. Изменять бюджет может только владелец.'}
          </p>
        </div>
        <div className="ks-row">
          {canManage ? (
            <Button size="sm" onClick={openCreate}>
              Задать бюджет
            </Button>
          ) : (
            <LinkButton to="/actions" variant="outline" size="sm">
              К действиям
            </LinkButton>
          )}
        </div>
      </div>

      {rows.length > 0 ? (
        <div className={styles.kpiRow}>
          <Stat label="Лимит" value={money(totals.limit, currency)} hint="Сумма всех бюджетов" />
          <Stat label="Зарезервировано" value={money(totals.reserved, currency)} hint="Утверждённые премии" />
          <Stat label="Израсходовано" value={money(totals.spent, currency)} hint="Выполненные премии" />
          <Stat
            label="Остаток"
            value={money(totals.remaining, currency)}
            tone={totals.remaining < 0 ? 'danger' : 'ok'}
            hint={totals.remaining < 0 ? 'Есть превышение бюджета' : 'Доступно к утверждению'}
          />
        </div>
      ) : null}

      <Card tight>
        {budgets.isLoading ? (
          <div className="ks-col" style={{ gap: 10, padding: 16 }} aria-busy>
            <Skeleton height={34} />
            <Skeleton height={34} />
            <Skeleton height={34} />
          </div>
        ) : unavailable ? (
          <EmptyState
            icon="₽"
            title="Раздел в разработке"
            description="Сервер пока не отдаёт бюджеты. Как только модуль будет включён, здесь появятся лимиты, резерв и остатки — без демонстрационных сумм."
            action={
              <LinkButton to="/" variant="outline" size="sm">
                Вернуться в «Мою очередь»
              </LinkButton>
            }
          />
        ) : budgets.isError ? (
          <ErrorState
            title="Не удалось загрузить бюджеты"
            message={errorText(budgets.error)}
            onRetry={() => void budgets.refetch()}
          />
        ) : rows.length === 0 ? (
          <EmptyState
            icon="₽"
            title="Бюджеты не заданы"
            description="Пока лимит не задан, премии утверждать нельзя: сервер вернёт ошибку «бюджет не задан». Задайте бюджет на период — общий или по подразделению."
            action={
              canManage ? (
                <Button size="sm" onClick={openCreate}>
                  Задать первый бюджет
                </Button>
              ) : (
                <span className="ks-xs">Задать бюджет может владелец организации.</span>
              )
            }
          />
        ) : (
          <div className="ks-table-wrap">
            <table className="ks-table" aria-label="Бюджеты мотивации">
              <caption className="ks-visually-hidden">
                Бюджеты: {rows.length} {plural(rows.length, 'запись', 'записи', 'записей')}
              </caption>
              <thead>
                <tr>
                  <th scope="col">Период</th>
                  <th scope="col">Подразделение</th>
                  <th scope="col" className="ks-table__num">
                    Лимит
                  </th>
                  <th scope="col" className="ks-table__num">
                    Резерв
                  </th>
                  <th scope="col" className="ks-table__num">
                    Расход
                  </th>
                  <th scope="col" className="ks-table__num">
                    Остаток
                  </th>
                  <th scope="col">Использование</th>
                  {canManage ? <th scope="col" /> : null}
                </tr>
              </thead>
              <tbody>
                {rows.map((budget) => {
                  const limit = limitOf(budget)
                  const used = Math.max(0, limit - Number(budget.remaining ?? 0))
                  const over = Number(budget.remaining ?? 0) < 0
                  const share = limit > 0 ? used / limit : 0
                  return (
                    <tr key={budget.id}>
                      <td className="ks-nums">
                        {formatRangeRu(budget.periodStart, budget.periodEnd)}
                        {over ? (
                          <Badge tone="danger" title="Остаток отрицательный">
                            превышение
                          </Badge>
                        ) : null}
                      </td>
                      <td>
                        {budget.departmentId
                          ? budget.departmentName ?? departmentNames.get(budget.departmentId) ?? 'Подразделение'
                          : 'Вся организация'}
                      </td>
                      <td className="ks-table__num ks-nums">{money(budget.limit, budget.currency ?? currency)}</td>
                      <td className="ks-table__num ks-nums">{money(budget.reserved, budget.currency ?? currency)}</td>
                      <td className="ks-table__num ks-nums">{money(budget.spent, budget.currency ?? currency)}</td>
                      <td className={`ks-table__num ks-nums ${over ? styles.negative : ''}`}>
                        {money(budget.remaining, budget.currency ?? currency)}
                      </td>
                      <td>
                        <div className={styles.usage}>
                          <Progress
                            value={used}
                            max={limit || 1}
                            label={`Использование бюджета: ${Math.round(share * 100)} %`}
                            valueText={`${money(used, budget.currency ?? currency)} из ${money(limit, budget.currency ?? currency)}`}
                            tone={over ? 'danger' : share > 0.9 ? 'warn' : 'brand'}
                            height={6}
                          />
                          <span className="ks-xs ks-nums">{Math.round(share * 100)} %</span>
                        </div>
                      </td>
                      {canManage ? (
                        <td className="ks-table__num">
                          <Button variant="outline" size="sm" onClick={() => openEdit(budget)}>
                            Изменить
                          </Button>
                        </td>
                      ) : null}
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <p className="ks-xs">
        Резерв — суммы утверждённых премий, расход — выполненных. История изменений бюджета пишется в журнал аудита
        (FR-BUD-4). {canManage ? 'Сейчас' : 'На сегодня'} доступно{' '}
        {money(totals.remaining, currency)}.
      </p>

      {open ? (
        <BudgetDialog
          budget={editing}
          departments={departments.data ?? []}
          currency={currency}
          pending={create.isPending || update.isPending}
          submitError={submitError}
          onClose={() => setOpen(false)}
          onSubmit={async (body) => {
            setSubmitError(null)
            try {
              if (editing) {
                await update.mutateAsync({ id: editing.id, body })
                toast.push('Бюджет обновлён', 'success')
              } else {
                await create.mutateAsync(body)
                toast.push('Бюджет создан', 'success')
              }
              setOpen(false)
            } catch (error) {
              setSubmitError(errorText(error))
            }
          }}
        />
      ) : null}
    </div>
  )
}

function BudgetDialog({
  budget,
  departments,
  currency,
  pending,
  submitError,
  onClose,
  onSubmit,
}: {
  budget: BudgetDto | null
  departments: { id: string; name: string }[]
  currency: string
  pending: boolean
  submitError: string | null
  onClose: () => void
  onSubmit: (body: BudgetInput) => Promise<void>
}) {
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<BudgetForm>({
    resolver: zodResolver(budgetSchema),
    defaultValues: {
      departmentId: budget?.departmentId ?? '',
      periodStart: budget?.periodStart ?? todayIso(),
      periodEnd: budget?.periodEnd ?? '',
      amount: budget ? String(limitOf(budget)) : '',
    },
  })

  const submit = handleSubmit(async (values) => {
    await onSubmit({
      departmentId: values.departmentId || null,
      periodStart: values.periodStart,
      periodEnd: values.periodEnd,
      amount: String(Number(values.amount)),
      currency,
    })
  })

  return (
    <Modal
      open
      onClose={onClose}
      title={budget ? 'Изменить бюджет' : 'Новый бюджет'}
      description="Бюджет задаётся на период и подразделение. Пустое подразделение — вся организация."
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={pending}>
            Отмена
          </Button>
          <Button type="submit" form="budget-form" loading={pending}>
            {budget ? 'Сохранить' : 'Создать'}
          </Button>
        </>
      }
    >
      <form id="budget-form" onSubmit={submit} noValidate className="ks-col" style={{ gap: 12 }}>
        <Field label="Подразделение" htmlFor="budget-department" hint="Пустое значение — бюджет всей организации">
          <select id="budget-department" className="ks-select" {...register('departmentId')}>
            <option value="">Вся организация</option>
            {departments.map((item) => (
              <option key={item.id} value={item.id}>
                {item.name}
              </option>
            ))}
          </select>
        </Field>

        <div className={styles.formRow}>
          <Field label="Начало периода" required htmlFor="budget-start" error={errors.periodStart?.message}>
            <input id="budget-start" className="ks-input" type="date" {...register('periodStart')} />
          </Field>
          <Field label="Конец периода" required htmlFor="budget-end" error={errors.periodEnd?.message}>
            <input id="budget-end" className="ks-input" type="date" {...register('periodEnd')} />
          </Field>
        </div>

        <Field
          label={`Лимит, ${currency}`}
          required
          htmlFor="budget-amount"
          error={errors.amount?.message}
          hint="Сумма, из которой резервируются премии"
        >
          <input id="budget-amount" className="ks-input" inputMode="decimal" {...register('amount')} />
        </Field>

        {submitError ? (
          <div className="ks-banner ks-banner--danger" role="alert">
            {submitError}
          </div>
        ) : null}

        {budget ? (
          <p className="ks-xs">
            Сейчас: лимит {money(budget.limit, budget.currency ?? currency)}, резерв {money(budget.reserved, budget.currency ?? currency)},
            расход {money(budget.spent, budget.currency ?? currency)}. Изменение записывается в аудит.
          </p>
        ) : (
          <p className="ks-xs">Изменение бюджета записывается в журнал аудита с автором и датой.</p>
        )}
      </form>
    </Modal>
  )
}
