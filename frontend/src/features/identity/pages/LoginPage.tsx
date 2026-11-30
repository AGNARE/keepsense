import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { ApiError, request } from '@/api/client'
import { Button, Field } from '@/design/ui'
import { useAuth } from '@/app/auth'
import styles from '../auth.module.css'

const schema = z.object({
  email: z.string().email('Укажите корректный e-mail'),
  password: z.string().min(1, 'Введите пароль'),
})

type FormValues = z.infer<typeof schema>

export function LoginPage() {
  const { login, me } = useAuth()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const queryClient = useQueryClient()
  const [error, setError] = useState<string | null>(null)

  const setupStatus = useQuery({
    queryKey: ['setup-status'],
    queryFn: () => request<{ configured: boolean }>('/setup/status'),
    retry: false,
  })

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema), defaultValues: { email: '', password: '' } })

  useEffect(() => {
    if (setupStatus.data && !setupStatus.data.configured) {
      navigate('/setup', { replace: true })
    }
  }, [setupStatus.data, navigate])

  useEffect(() => {
    if (me) {
      navigate(params.get('next') ?? '/', { replace: true })
    }
  }, [me, navigate, params])

  const submit = handleSubmit(async (values) => {
    setError(null)
    try {
      await login(values.email.trim(), values.password)
      await queryClient.invalidateQueries({ queryKey: ['me'] })
      navigate(params.get('next') ?? '/', { replace: true })
    } catch (apiError) {
      if (apiError instanceof ApiError) {
        setError(
          apiError.code === 'ACCOUNT_LOCKED'
            ? apiError.message
            : apiError.status === 401
              ? 'Неверная почта или пароль'
              : apiError.message,
        )
      } else {
        setError('Не удалось войти. Проверьте соединение')
      }
    }
  })

  return (
    <div className={styles.page}>
      <section className={styles.left}>
        <div className={styles.brand}>
          <div className={styles.logo}>K</div>
          <span className={styles.logoText}>KeepSense</span>
        </div>
        <div>
          <h1 className={styles.headline}>Замечайте риск потери людей вовремя — и превращайте его в решение</h1>
          <p className={styles.sub}>
            Мы не ведём ваши задачи и кадры. Мы превращаем их в решения по людям и показываем, сработали ли они.
          </p>
          <div className={styles.bullets}>
            <div className={styles.bullet}>
              <span className={styles.bulletIcon} aria-hidden>
                ◉
              </span>
              <div>
                <strong>Ранние сигналы вместо постфактума.</strong> Нагрузка, KPI, переработки, настроение и встречи 1:1 —
                в одной карточке с объяснением.
              </div>
            </div>
            <div className={styles.bullet}>
              <span className={styles.bulletIcon} aria-hidden>
                ✓
              </span>
              <div>
                <strong>Мера с бюджетом и согласованием.</strong> Решение проходит утверждение, исполнение и проверку
                результата через 30/60/90 дней.
              </div>
            </div>
            <div className={styles.bullet}>
              <span className={styles.bulletIcon} aria-hidden>
                ⓘ
              </span>
              <div>
                <strong>Человек принимает решение.</strong> Модель рекомендует и объясняет. Риск — это уровень внимания,
                а не приговор.
              </div>
            </div>
          </div>
        </div>
        <p className={styles.footnote}>
          Оценка риска не используется для наказаний, понижений или увольнений. Сотрудник видит, какие данные о нём
          используются.
        </p>
      </section>

      <section className={styles.right}>
        <div className={styles.card}>
          <div className="ks-col" style={{ gap: 4 }}>
            <h2 className="ks-h1" style={{ fontSize: 22 }}>
              Вход в систему
            </h2>
            <span className="ks-xs">Используйте рабочую почту и пароль</span>
          </div>

          {error ? (
            <div className={styles.error} role="alert">
              {error}
            </div>
          ) : null}

          <form className={styles.form} onSubmit={submit} noValidate>
            <Field label="Рабочая почта" required htmlFor="email" error={errors.email?.message}>
              <input
                id="email"
                className="ks-input"
                type="email"
                autoComplete="username"
                autoFocus
                placeholder="name@company.kz"
                {...register('email')}
              />
            </Field>
            <Field label="Пароль" required htmlFor="password" error={errors.password?.message}>
              <input
                id="password"
                className="ks-input"
                type="password"
                autoComplete="current-password"
                placeholder="••••••••••"
                {...register('password')}
              />
            </Field>
            <Button type="submit" size="lg" loading={isSubmitting} block>
              Войти
            </Button>
          </form>

          <div className={styles.linkRow}>
            <span>Забыли пароль?</span>
            <span>Сброс — у вашего HR</span>
          </div>
          <div className="ks-xs">
            Нет доступа? <Link to="/setup">Первичная настройка</Link>
          </div>
        </div>
      </section>
    </div>
  )
}
