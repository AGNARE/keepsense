import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { ApiError, request } from '@/api/client'
import { Button, Field } from '@/design/ui'
import { useAuth } from '@/app/auth'
import type { MeResponse } from '@/api/types'
import styles from '../auth.module.css'

const schema = z.object({
  organizationName: z.string().min(2, 'Название компании — минимум 2 символа'),
  currency: z.string().length(3),
  timezone: z.string().min(3),
  fullName: z.string().min(2, 'Укажите имя и фамилию'),
  email: z.string().email('Укажите корректный e-mail'),
  password: z.string().min(10, 'Пароль — минимум 10 символов'),
})

type FormValues = z.infer<typeof schema>

export function SetupPage() {
  const navigate = useNavigate()
  const { setMe } = useAuth()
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
  } = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      organizationName: '',
      currency: 'KGS',
      timezone: 'Asia/Bishkek',
      fullName: '',
      email: '',
      password: '',
    },
  })

  useEffect(() => {
    if (setupStatus.data?.configured) {
      navigate('/login', { replace: true })
    }
  }, [setupStatus.data, navigate])

  const submit = handleSubmit(async (values) => {
    setError(null)
    try {
      const me = await request<MeResponse>('/setup', { method: 'POST', body: values })
      setMe(me)
      await queryClient.invalidateQueries({ queryKey: ['me'] })
      navigate('/', { replace: true })
    } catch (apiError) {
      if (apiError instanceof ApiError) {
        setError(apiError.detail ?? apiError.message)
      } else {
        setError('Не удалось создать организацию')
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
          <h1 className={styles.headline}>Первый запуск: создайте организацию и владельца</h1>
          <p className={styles.sub}>
            Это единственный экран начальной настройки. После создания он перестанет быть доступен, а владелец сможет
            пригласить HR и руководителей.
          </p>
          <div className={styles.bullets}>
            <div className={styles.bullet}>
              <span className={styles.bulletIcon} aria-hidden>
                1
              </span>
              <div>Организация, валюта и часовой пояс определяют рабочий календарь и денежные расчёты.</div>
            </div>
            <div className={styles.bullet}>
              <span className={styles.bulletIcon} aria-hidden>
                2
              </span>
              <div>Владелец сразу получает права администратора: пригласить HR и настроить пороги риска.</div>
            </div>
            <div className={styles.bullet}>
              <span className={styles.bulletIcon} aria-hidden>
                3
              </span>
              <div>Пароль — минимум 10 символов; хранится в виде Argon2id-хеша.</div>
            </div>
          </div>
        </div>
        <p className={styles.footnote}>
          Демо-данные включаются отдельным профилем и всегда помечаются баннером «Демо-режим».
        </p>
      </section>

      <section className={styles.right}>
        <div className={styles.card} style={{ width: 'min(460px, 100%)' }}>
          <div className="ks-col" style={{ gap: 4 }}>
            <h2 className="ks-h1" style={{ fontSize: 22 }}>
              Настройка организации
            </h2>
            <span className="ks-xs">Шаг 1 из 1 — заполните данные компании и владельца</span>
          </div>

          {error ? (
            <div className={styles.error} role="alert">
              {error}
            </div>
          ) : null}

          <form className={styles.form} onSubmit={submit} noValidate>
            <Field label="Название компании" required htmlFor="organizationName" error={errors.organizationName?.message}>
              <input id="organizationName" className="ks-input" placeholder="ОсОО «Пример»" {...register('organizationName')} />
            </Field>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <Field label="Валюта" required htmlFor="currency">
                <select id="currency" className="ks-select" {...register('currency')}>
                  <option value="KGS">KGS — сом</option>
                  <option value="KZT">KZT — тенге</option>
                  <option value="RUB">RUB — рубль</option>
                  <option value="USD">USD — доллар</option>
                </select>
              </Field>
              <Field label="Часовой пояс" required htmlFor="timezone">
                <select id="timezone" className="ks-select" {...register('timezone')}>
                  <option value="Asia/Bishkek">Asia/Bishkek</option>
                  <option value="Asia/Almaty">Asia/Almaty</option>
                  <option value="Asia/Tashkent">Asia/Tashkent</option>
                  <option value="Europe/Moscow">Europe/Moscow</option>
                  <option value="Asia/Dubai">Asia/Dubai</option>
                </select>
              </Field>
            </div>
            <Field label="Ваше имя и фамилия" required htmlFor="fullName" error={errors.fullName?.message}>
              <input id="fullName" className="ks-input" placeholder="Айгуль Садыкова" {...register('fullName')} />
            </Field>
            <Field label="Рабочая почта владельца" required htmlFor="email" error={errors.email?.message}>
              <input id="email" className="ks-input" type="email" autoComplete="username" {...register('email')} />
            </Field>
            <Field
              label="Пароль"
              required
              htmlFor="password"
              error={errors.password?.message}
              hint="Не короче 10 символов, не из списка популярных"
            >
              <input id="password" className="ks-input" type="password" autoComplete="new-password" {...register('password')} />
            </Field>
            <Button type="submit" size="lg" loading={isSubmitting} block>
              Создать организацию
            </Button>
          </form>
        </div>
      </section>
    </div>
  )
}
