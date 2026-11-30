import { Link } from 'react-router-dom'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { useAuth } from '@/app/auth'
import { useChangePassword, useEmployee } from '@/api/hooks'
import {
  Badge,
  Button,
  Card,
  ErrorState,
  Field,
  LinkButton,
  PageHeader,
  Skeleton,
  useToast,
} from '@/design/ui'
import { EMPLOYEE_STATUSES, GRADES, ROLES, meta } from '@/shared/enums'
import { formatDateRu } from '@/shared/dates'
import { errorText } from '@/shared/errors'
import styles from './ProfilePage.module.css'

const passwordSchema = z
  .object({
    currentPassword: z.string().min(1, 'Введите текущий пароль'),
    newPassword: z
      .string()
      .min(10, 'Минимум 10 символов')
      .refine((value) => !/^\d+$/.test(value), 'Пароль не должен состоять только из цифр'),
    confirmPassword: z.string().min(1, 'Повторите новый пароль'),
  })
  .refine((value) => value.newPassword === value.confirmPassword, {
    path: ['confirmPassword'],
    message: 'Пароли не совпадают',
  })

type PasswordForm = z.infer<typeof passwordSchema>

/** Профиль пользователя и смена пароля (раздел 3.7). */
export function ProfilePage() {
  const { me } = useAuth()
  const employee = useEmployee(me?.user.employeeId)
  const changePassword = useChangePassword()
  const toast = useToast()

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<PasswordForm>({
    resolver: zodResolver(passwordSchema),
    defaultValues: { currentPassword: '', newPassword: '', confirmPassword: '' },
  })

  const submit = handleSubmit(async (values) => {
    try {
      await changePassword.mutateAsync({ currentPassword: values.currentPassword, newPassword: values.newPassword })
      toast.push('Пароль изменён. Другие сессии продолжают работать', 'success')
      reset()
    } catch (error) {
      toast.push(errorText(error), 'error')
    }
  })

  if (!me) return null

  return (
    <div className={styles.page}>
      <PageHeader
        title="Мой профиль"
        subtitle="Данные учётной записи и пароль. Профиль сотрудника редактирует HR."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Мой профиль' }]}
        badge={<Badge tone="outline">{meta(ROLES, me.user.role).label}</Badge>}
        actions={<LinkButton to="/me/data" variant="outline" size="sm">Мои данные</LinkButton>}
      />

      <div className={styles.grid}>
        <Card title="Учётная запись">
          <dl className={styles.profile}>
            <div>
              <dt>ФИО</dt>
              <dd>{me.user.fullName}</dd>
            </div>
            <div>
              <dt>Рабочая почта</dt>
              <dd>{me.user.email}</dd>
            </div>
            <div>
              <dt>Роль</dt>
              <dd>{meta(ROLES, me.user.role).label}</dd>
            </div>
            <div>
              <dt>Организация</dt>
              <dd>{me.organization.name}</dd>
            </div>
            <div>
              <dt>Часовой пояс</dt>
              <dd>{me.organization.timezone}</dd>
            </div>
            <div>
              <dt>Валюта</dt>
              <dd>{me.organization.currency}</dd>
            </div>
          </dl>
        </Card>

        <Card title="Карточка сотрудника">
          {employee.isLoading ? (
            <div className="ks-col" style={{ gap: 8 }} aria-busy>
              <Skeleton height={16} />
              <Skeleton height={16} width="70%" />
            </div>
          ) : employee.isError ? (
            <ErrorState
              title="Карточка недоступна"
              message={errorText(employee.error)}
              onRetry={() => void employee.refetch()}
              retryLabel="Повторить"
            />
          ) : employee.data ? (
            <div className="ks-col" style={{ gap: 10 }}>
              <dl className={styles.profile}>
                <div>
                  <dt>Подразделение</dt>
                  <dd>{employee.data.departmentName ?? '—'}</dd>
                </div>
                <div>
                  <dt>Должность</dt>
                  <dd>{employee.data.position ?? '—'}</dd>
                </div>
                <div>
                  <dt>Грейд</dt>
                  <dd>{meta(GRADES, employee.data.grade).label}</dd>
                </div>
                <div>
                  <dt>Руководитель</dt>
                  <dd>
                    {employee.data.managerId && employee.data.managerName ? (
                      <Link to={`/people/${employee.data.managerId}`}>{employee.data.managerName}</Link>
                    ) : (
                      '—'
                    )}
                  </dd>
                </div>
                <div>
                  <dt>Дата приёма</dt>
                  <dd className="ks-nums">{formatDateRu(employee.data.hireDate, 'd MMM yyyy')}</dd>
                </div>
                <div>
                  <dt>Статус</dt>
                  <dd>
                    <Badge tone={meta(EMPLOYEE_STATUSES, employee.data.status).tone}>
                      {meta(EMPLOYEE_STATUSES, employee.data.status).label}
                    </Badge>
                  </dd>
                </div>
              </dl>
              <Link to={`/people/${employee.data.id}`} className="ks-xs">
                Открыть карточку в разделе «Люди»
              </Link>
            </div>
          ) : null}
        </Card>

        <Card title="Смена пароля" className={styles.passwordCard}>
          <form onSubmit={submit} noValidate className="ks-col" style={{ gap: 12 }}>
            <Field label="Текущий пароль" required htmlFor="current-password" error={errors.currentPassword?.message}>
              <input
                id="current-password"
                className="ks-input"
                type="password"
                autoComplete="current-password"
                {...register('currentPassword')}
              />
            </Field>
            <Field
              label="Новый пароль"
              required
              htmlFor="new-password"
              error={errors.newPassword?.message}
              hint="Минимум 10 символов, не только цифры, не из списка распространённых"
            >
              <input
                id="new-password"
                className="ks-input"
                type="password"
                autoComplete="new-password"
                {...register('newPassword')}
              />
            </Field>
            <Field label="Повторите пароль" required htmlFor="confirm-password" error={errors.confirmPassword?.message}>
              <input
                id="confirm-password"
                className="ks-input"
                type="password"
                autoComplete="new-password"
                {...register('confirmPassword')}
              />
            </Field>
            <div className="ks-row" style={{ justifyContent: 'flex-end' }}>
              <Button type="submit" loading={isSubmitting}>
                Изменить пароль
              </Button>
            </div>
          </form>
          <p className="ks-xs" style={{ marginTop: 10 }}>
            Если вы забыли пароль — HR создаст одноразовую ссылку сброса. Почта может быть отключена, тогда ссылку
            передают лично.
          </p>
        </Card>
      </div>
    </div>
  )
}
