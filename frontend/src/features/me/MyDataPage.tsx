import { Link } from 'react-router-dom'
import { useAuth } from '@/app/auth'
import { Badge, Card, PageHeader } from '@/design/ui'
import { FEATURE_GUIDE, FEATURES, FEATURE_ORDER, meta, plural } from '@/shared/enums'
import styles from './MePages.module.css'

/**
 * UX-ST-7 / BR-PRIV-1, BR-ETH-1: «Мои данные и как они используются».
 * Страница ничего не считает и не запрашивает риск: сотруднику его балл и уровень не показываются ни при каких условиях.
 */
export function MyDataPage() {
  const { has, me } = useAuth()
  const total = FEATURE_ORDER.length

  return (
    <div className={styles.page}>
      <PageHeader
        title="Мои данные и как они используются"
        subtitle="Какие сведения о вас участвуют в расчёте, откуда они берутся и что видят руководитель и HR. Оценка нужна, чтобы вовремя предложить поддержку, и не используется для наказаний."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Мои данные' }]}
        badge={<Badge tone="outline">{`${total} ${plural(total, 'признак', 'признака', 'признаков')}`}</Badge>}
      />

      <p className={styles.notice}>
        Мы собираем только то, что нужно для расчёта: {total} {plural(total, 'признак', 'признака', 'признаков')}. Балл
        и уровень внимания по вам эта страница не показывает — сотрудник не видит свою индивидуальную оценку (BR-PRIV-1).
      </p>

      <Card title="Какие данные используются" actions={<span className="ks-xs">источник указан у каждого признака</span>}>
        <div className={styles.features}>
          {FEATURE_ORDER.map((code) => {
            const guide = FEATURE_GUIDE[code]
            const feature = meta(FEATURES, code)
            const link = guide?.link && (!guide.permission || has(guide.permission)) ? guide.link : null
            return (
              <div key={code} className={styles.feature}>
                <span className={styles.featureName}>{feature.label}</span>
                <span className={styles.featureHint}>
                  {description(code)}
                  {link ? (
                    <>
                      {' '}
                      <Link to={link}>Посмотреть источник</Link>
                    </>
                  ) : null}
                </span>
                <span className={styles.featureSource}>{guide?.source}</span>
              </div>
            )
          })}
        </div>
      </Card>

      <div className={styles.columns}>
        <Card title="Что видит руководитель">
          <ul className={styles.list}>
            <li>Уровень внимания по вашей команде и причины, которые на него влияют.</li>
            <li>Ваши задачи, часы и отсутствия в рамках команды.</li>
            <li>Пульс — только средние значения по группе, не ваши отдельные ответы.</li>
            <li>Факт встреч 1:1: дата и статус, без текста заметок другого человека.</li>
          </ul>
        </Card>

        <Card title="Что видит HR">
          <ul className={styles.list}>
            <li>Признаки и их источники — чтобы проверить корректность данных.</li>
            <li>Историю уровня внимания и основания предложенных мер.</li>
            <li>Факт прохождения пульса. Отдельные ответы в интерфейсе не показываются.</li>
            <li>Ваши поощрения — если они утверждены или выплачены.</li>
          </ul>
        </Card>
      </div>

      <Card title="Чего здесь нет и почему">
        <div className="ks-col" style={{ gap: 12 }}>
          <p className="ks-sm" style={{ margin: 0 }}>
            На этой странице нет вашего балла риска, уровня и рекомендаций. Это осознанное решение: оценка описывает
            ситуацию с данными и нагрузкой, а не человека, и не должна восприниматься как приговор.
          </p>
          <ul className={styles.list}>
            <li>Оценка не используется для наказания, понижения, увольнения или ухудшения условий (BR-ETH-1).</li>
            <li>Любая мера по сотруднику проходит через предложение и согласование человеком.</li>
            <li>Оклад других сотрудников, заметки руководителя и чужие ответы вам недоступны.</li>
          </ul>
          <div className="ks-row" style={{ gap: 10, flexWrap: 'wrap' }}>
            <Link to="/profile" className="ks-btn ks-btn--outline ks-btn--sm">
              Мой профиль
            </Link>
            {has('survey.take') ? (
              <Link to="/surveys" className="ks-btn ks-btn--outline ks-btn--sm">
                Пульс-опрос
              </Link>
            ) : null}
            {has('timeentry.write') ? (
              <Link to="/time" className="ks-btn ks-btn--outline ks-btn--sm">
                Мои часы
              </Link>
            ) : null}
            {has('action.read') ? (
              <Link to="/me/rewards" className="ks-btn ks-btn--outline ks-btn--sm">
                Мои поощрения
              </Link>
            ) : null}
          </div>
        </div>
      </Card>

      <Card title="Покрытие данных" actions={<Badge tone="ai">AI</Badge>}>
        <div className="ks-col" style={{ gap: 8 }}>
          <p className="ks-sm" style={{ margin: 0 }}>
            Чем больше признаков рассчитано по фактическим данным, тем точнее оценка. Если данных мало, система честно
            пишет «недостаточно данных» вместо догадки. Всего в расчёте участвует {total}{' '}
            {plural(total, 'признак', 'признака', 'признаков')} — лишнего мы не собираем.
          </p>
          <span className="ks-xs">
            Организация: {me?.organization.name}. Часовой пояс расчётов: {me?.organization.timezone}. Если какие-то
            данные неполные, вы можете дополнить их: часы — на экране «Часы и отсутствия», оценку — через пульс.
          </span>
          {has('timeentry.write') ? (
            <div>
              <Link to="/time" className="ks-btn ks-btn--outline ks-btn--sm">
                Дополнить часы
              </Link>
            </div>
          ) : null}
        </div>
      </Card>
    </div>
  )
}

function description(code: string): string {
  switch (code) {
    case 'salary_ratio':
      return 'Сравнение оклада со средним по грейду — помогает заметить несправедливость в оплате, а не оценить человека.'
    case 'workload_index':
      return 'Сколько часов осталось по открытым задачам относительно доступного времени.'
    case 'kpi_score':
      return 'Результат за последний полный месяц: сроки, переоткрытия и оценка руководителя.'
    case 'tenure_months':
      return 'Сколько полных месяцев вы работаете в компании.'
    case 'satisfaction':
      return 'Средняя оценка ваших ответов на пульс за 90 дней.'
    case 'missed_1on1_ratio':
      return 'Доля пропущенных встреч 1:1 за 90 дней. Отменённые встречи не учитываются.'
    case 'overtime_ratio':
      return 'Часы сверх нормы за последние 30 дней относительно доступного времени.'
    default:
      return 'Признак участвует в расчёте и обновляется автоматически.'
  }
}
