import { Link, useSearchParams } from 'react-router-dom'
import { useAuth } from '@/app/auth'
import { useEmployee, useEmployeeRecommendation } from '@/api/hooks'
import { AiBadge, Badge, Card, LinkButton, PageHeader, Skeleton } from '@/design/ui'
import { SEGMENTS, meta } from '@/shared/enums'
import styles from './ActionNewPage.module.css'

/**
 * UX-HR-5n: адрес формы предложения действия заведён уже сейчас, чтобы из карточки сотрудника
 * и рекомендации вела постоянная ссылка. Сама форма появится на этапе M4.
 */
export function ActionNewPage() {
  const [params] = useSearchParams()
  const { has } = useAuth()
  const employeeId = params.get('employee') ?? undefined
  const employee = useEmployee(has('employee.read') ? employeeId : undefined)
  const recommendation = useEmployeeRecommendation(has('reco.read') ? employeeId : undefined)

  return (
    <div className={styles.page}>
      <PageHeader
        title="Предложение действия"
        subtitle="Форма с предзаполнением: сотрудник, основание, предлагаемый уровень. Появится на этапе M4."
        crumbs={[
          { label: 'Главная', to: '/' },
          { label: 'Действия', to: '/actions' },
          { label: 'Новое предложение' },
        ]}
        actions={
          employeeId ? (
            <LinkButton to={`/people/${employeeId}`} variant="outline" size="sm">
              Вернуться в карточку
            </LinkButton>
          ) : null
        }
      />

      <div className={styles.grid}>
        <Card title="Что будет в форме">
          <ol className={styles.steps}>
            <li>
              <span className={styles.stepIndex}>1</span>
              <span>
                <strong>Сотрудник и основание</strong>
                <span className="ks-xs">Подставляются из карточки и рекомендации, менять вручную не нужно.</span>
              </span>
            </li>
            <li>
              <span className={styles.stepIndex}>2</span>
              <span>
                <strong>Тип и уровень</strong>
                <span className="ks-xs">Мера удержания без суммы или поощрение уровня S/M/L — сумму считает сервер.</span>
              </span>
            </li>
            <li>
              <span className={styles.stepIndex}>3</span>
              <span>
                <strong>Ответственный и срок</strong>
                <span className="ks-xs">После отправки действие уходит на согласование и попадает в очередь HR.</span>
              </span>
            </li>
          </ol>
          <div className="ks-banner ks-banner--brand" style={{ marginTop: 12 }}>
            Пока форма не готова, предложение можно обсудить в карточке сотрудника: там видны сигналы, рекомендация и
            история действий.
          </div>
        </Card>

        <Card title="Контекст">
          {employee.isLoading ? (
            <Skeleton height={64} />
          ) : employee.data ? (
            <div className="ks-col" style={{ gap: 8 }}>
              <span className="ks-micro">Сотрудник</span>
              <Link to={`/people/${employee.data.id}`} className="ks-h2">
                {employee.data.fullName}
              </Link>
              <span className="ks-xs">
                {employee.data.position ?? 'Должность не указана'} · {employee.data.departmentName ?? 'Подразделение не указано'}
              </span>
              {recommendation.data ? (
                <div className="ks-col" style={{ gap: 6 }}>
                  <span className="ks-row" style={{ gap: 6 }}>
                    <span className="ks-micro">Рекомендация</span>
                    <AiBadge />
                    <Badge tone={meta(SEGMENTS, recommendation.data.segment).tone}>
                      {meta(SEGMENTS, recommendation.data.segment).label}
                    </Badge>
                  </span>
                  <p className="ks-sm">{recommendation.data.text}</p>
                </div>
              ) : (
                <span className="ks-xs">Рекомендация пока не рассчитана.</span>
              )}
            </div>
          ) : employeeId ? (
            <span className="ks-xs">Карточка сотрудника недоступна — ссылка могла устареть.</span>
          ) : (
            <span className="ks-xs">
              Предложение без сотрудника создать нельзя: форма открывается из карточки сотрудника или из рекомендации.
            </span>
          )}
        </Card>
      </div>
    </div>
  )
}
