import { useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { ApiError, request } from '@/api/client'
import { Button, Field } from '@/design/ui'
import styles from '../auth.module.css'

const schema = z
  .object({
    password: z.string().min(10, 'Пароль — минимум 10 символов'),
    confirm: z.string(),
  })
  .refine((values) => values.password === values.confirm, {
    path: ['confirm'],
    message: 'Пароли не совпадают',
  })

type FormValues = z.infer<typeof schema>

/** Активация приглашения и сброс пароля: одна страница, токен в URL (UX-AUTH-2, FR-SRV-4-подобная логика). */
export function ActivatePage() {
  const { token } = useParams<{ token: string }>()
  const navigate = useNavigate()
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState(false)

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema), defaultValues: { password: '', confirm: '' } })

  const submit = handleSubmit(async (values) => {
    setError(null)
    try {
      await request<void>('/auth/activate', {
        method: 'POST',
        body: { token, password: values.password },
      })
      setDone(true)
      window.setTimeout(() => navigate('/login', { replace: true }), 1200)
    } catch (apiError) {
      setError(apiError instanceof ApiError ? apiError.message : 'Ссылка недействительна')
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
          <h1 className={styles.headline}>Задайте пароль — и вы в системе</h1>
          <p className={styles.sub}>
            Ссылка одноразовая и действует ограниченное время. После активации вы попадёте на свою «Мою очередь».
          </p>
        </div>
        <p className={styles.footnote}>
          Если ссылка не работает, попросите HR выпустить новую: «Пользователи» → «Сбросить пароль».
        </p>
      </section>

      <section className={styles.right}>
        <div className={styles.card}>
          <h2 className="ks-h1" style={{ fontSize: 22 }}>
            {done ? 'Пароль сохранён' : 'Новый пароль'}
          </h2>
          {done ? (
            <div className="ks-banner ks-banner--brand">Готово. Сейчас перейдём к входу…</div>
          ) : (
            <>
              {error ? (
                <div className={styles.error} role="alert">
                  {error}
                </div>
              ) : null}
              <form className={styles.form} onSubmit={submit} noValidate>
                <Field label="Пароль" required htmlFor="password" error={errors.password?.message} hint="Минимум 10 символов">
                  <input id="password" className="ks-input" type="password" autoComplete="new-password" autoFocus {...register('password')} />
                </Field>
                <Field label="Повторите пароль" required htmlFor="confirm" error={errors.confirm?.message}>
                  <input id="confirm" className="ks-input" type="password" autoComplete="new-password" {...register('confirm')} />
                </Field>
                <Button type="submit" size="lg" loading={isSubmitting} block>
                  Сохранить пароль
                </Button>
              </form>
            </>
          )}
        </div>
      </section>
    </div>
  )
}
