import { Link } from 'react-router-dom'
import { Badge, Card, PageHeader } from '@/design/ui'
import { useAuth } from '@/app/auth'
import styles from './MetricsPage.module.css'

/**
 * UX-MT-1: обзорная страница метрик. Содержимое сюда не дублируется — только входы
 * в «Продукт» и «Результаты мер» (UX-6: один экран на один разрез).
 */
export function MetricsPage() {
  const { has } = useAuth()
  const cards = [
    {
      to: '/metrics/product',
      title: 'Продукт',
      text: 'DAU/WAU по ролям, отклик на пульс, покрытие данными, использование рекомендаций, воронка цикла и медиана кликов по сценариям.',
      badge: 'D-101',
    },
    {
      to: '/metrics/outcomes',
      title: 'Результаты мер',
      text: 'Эффективность мер по типам, динамика уровня внимания до и после, группы сравнения по удержанию, затраты и качество модели.',
      badge: 'MET-BIZ',
    },
  ]

  return (
    <div className={styles.page}>
      <PageHeader
        title="Метрики"
        subtitle="Два разреза: как используется продукт и что происходит с людьми после принятых решений. Значения считает сервер — пустых мест не заполняем."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Метрики' }]}
        badge={<Badge tone="outline">Только владелец и HR</Badge>}
      />

      <div className={styles.links}>
        {cards.map((card) => (
          <Link key={card.to} to={card.to} className={styles.linkCard}>
            <span className={styles.linkTitle}>
              {card.title}
              <span className={styles.linkArrow} aria-hidden>
                →
              </span>
            </span>
            <span className={styles.linkText}>{card.text}</span>
            <span className="ks-xs">Метрики {card.badge}</span>
          </Link>
        ))}
      </div>

      <Card title="Как читать эти числа">
        <ul className="ks-col" style={{ gap: 8, margin: 0, paddingLeft: 18 }}>
          <li className="ks-sm">
            Продуктовые метрики отвечают на вопрос «пользуются ли системой»: сколько людей заходят, доходят ли до
            первого действия, отвечают ли на пульс.
          </li>
          <li className="ks-sm">
            Результаты мер отвечают на вопрос «что изменилось у людей»: сработала ли мера, снизился ли уровень внимания,
            остались ли сотрудники.
          </li>
          <li className="ks-sm">
            Где данных не хватает, показывается «—» и пояснение. Ноль означает измеренный ноль, а не отсутствие данных.
          </li>
        </ul>
      </Card>

      {has('risk.read') ? (
        <p className="ks-xs" style={{ margin: 0 }}>
          За конкретными сотрудниками — в <Link to="/risk">радар рисков</Link>, за решениями — в{' '}
          <Link to="/actions">действия</Link>.
        </p>
      ) : null}
    </div>
  )
}
