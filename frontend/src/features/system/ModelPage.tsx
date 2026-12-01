import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { ApiError } from '@/api/client'
import { useAuth } from '@/app/auth'
import { useModels, useSelectModel } from '@/api/hooks'
import type { ModelCard } from '@/api/types'
import {
  Badge,
  Banner,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Modal,
  PageHeader,
  Skeleton,
  useToast,
} from '@/design/ui'
import { ALGORITHMS, DATA_ORIGINS, labelOf, number } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import styles from './ModelPage.module.css'

/** Метрики карточки модели (ML-контракт 9.7). Показываем только те, что реально пришли. */
const METRIC_LABELS: { key: string; label: string; digits: number }[] = [
  { key: 'roc_auc', label: 'ROC-AUC', digits: 3 },
  { key: 'pr_auc', label: 'PR-AUC', digits: 3 },
  { key: 'brier', label: 'Brier', digits: 3 },
  { key: 'ece', label: 'ECE (калибровка)', digits: 3 },
  { key: 'recall_at_top20', label: 'Recall@top20', digits: 3 },
]

/**
 * UX-HR-8m / S4: выбор алгоритма риска. Активная карточка выделена, смена — через подтверждение
 * с чекбоксом «пересчитать всех сейчас» (FR-RSK-3).
 */
export function ModelPage() {
  const { has } = useAuth()
  const toast = useToast()
  const models = useModels()
  const select = useSelectModel()

  const [pending, setPending] = useState<ModelCard | null>(null)
  const [recalculate, setRecalculate] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const cards = useMemo(() => models.data ?? [], [models.data])
  const mlUnavailable = cards.length > 0 && cards.every((card) => Object.keys(card.metrics ?? {}).length === 0)
  const active = cards.find((card) => card.active)
  const canSelect = has('model.select')
  const unavailable = models.isError && models.error instanceof ApiError && models.error.status === 404

  const confirm = async () => {
    if (!pending) return
    setError(null)
    try {
      await select.mutateAsync({ algorithm: pending.algorithm, recalculate })
      toast.push(
        recalculate
          ? 'Алгоритм применён, пересчёт всех сотрудников запущен'
          : 'Алгоритм применён. Пересчёт запустится ночью',
        'success',
      )
      setPending(null)
    } catch (cause) {
      setError(errorText(cause))
    }
  }

  return (
    <div className={styles.page}>
      <PageHeader
        title="Модель оценки риска"
        subtitle="Четыре алгоритма с общим контрактом. Метрики — с тестовой выборки; происхождение данных обучения указано на каждой карточке."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Система' }, { label: 'Модель' }]}
        badge={active ? <Badge tone="brand">Активен: {labelOf(ALGORITHMS, active.algorithm)}</Badge> : null}
      />

      {mlUnavailable ? (
        <Banner tone="warn" title="Метрики недоступны: ML-сервис не отвечает">
          Карточки алгоритмов получены, но без метрик качества. Выбрать алгоритм можно — расчёт риска продолжится
          встроенными правилами до восстановления ML-сервиса.
        </Banner>
      ) : null}

      {models.isLoading ? (
        <div className={styles.grid} aria-busy>
          {Array.from({ length: 4 }).map((_, index) => (
            <Skeleton key={index} height={260} />
          ))}
        </div>
      ) : unavailable ? (
        <Card>
          <EmptyState
            icon="◉"
            title="Карточки моделей недоступны"
            description="Сервер не отдал реестр моделей. Как только ML-сервис будет подключён, здесь появятся метрики и версии — без демонстрационных чисел."
            action={
              <Link to="/system/settings" className="ks-btn ks-btn--outline ks-btn--sm">
                К настройкам риска
              </Link>
            }
          />
        </Card>
      ) : models.isError ? (
        <Card>
          <ErrorState
            title="Не удалось загрузить модели"
            message={errorText(models.error)}
            onRetry={() => void models.refetch()}
          />
        </Card>
      ) : cards.length === 0 ? (
        <Card>
          <EmptyState icon="◉" title="Моделей пока нет" description="Реестр моделей пуст." />
        </Card>
      ) : (
        <div className={styles.grid}>
          {cards.map((card) => (
            <AlgorithmCard
              key={card.algorithm}
              card={card}
              canSelect={canSelect}
              pending={select.isPending}
              onChoose={() => {
                setError(null)
                setRecalculate(true)
                setPending(card)
              }}
            />
          ))}
        </div>
      )}

      <div className={styles.hintBox}>
        <strong className="ks-sm">Что происходит при смене алгоритма</strong>
        <span>
          Новые оценки риска считаются выбранным алгоритмом; существующие снимки сохраняют тот алгоритм, которым были
          посчитаны. Смена записывается в <Link to="/system/audit">журнал</Link>, пересчёт уровней по порогам — в{' '}
          <Link to="/system/settings">настройках</Link>.
        </span>
      </div>

      {pending ? (
        <Modal
          open
          onClose={() => setPending(null)}
          title={`Применить «${labelOf(ALGORITHMS, pending.algorithm)}»?`}
          description="Модель начнёт использоваться для новых оценок риска. Это решение записывается в журнал аудита."
          footer={
            <>
              <Button variant="outline" onClick={() => setPending(null)} disabled={select.isPending}>
                Отмена
              </Button>
              <Button onClick={() => void confirm()} loading={select.isPending}>
                Применить
              </Button>
            </>
          }
        >
          <div className="ks-col" style={{ gap: 12 }}>
            <label className={styles.confirmRow}>
              <input
                type="checkbox"
                checked={recalculate}
                onChange={(event) => setRecalculate(event.target.checked)}
              />
              <span className="ks-col" style={{ gap: 2 }}>
                <span className="ks-sm">Применить и пересчитать всех сейчас?</span>
                <span className="ks-xs">
                  Снимется новая оценка для всех активных сотрудников. Если снять галочку, новые оценки появятся
                  только после ночного пересчёта.
                </span>
              </span>
            </label>

            <div className={styles.hintBox}>
              <span>
                Версия: {pending.version ?? '—'} · данные обучения:{' '}
                {pending.dataOrigin ? labelOf(DATA_ORIGINS, pending.dataOrigin, 'не указаны') : 'не указаны'}
              </span>
            </div>

            {error ? (
              <div className="ks-banner ks-banner--danger" role="alert">
                {error}
              </div>
            ) : null}
          </div>
        </Modal>
      ) : null}
    </div>
  )
}

function AlgorithmCard({
  card,
  canSelect,
  pending,
  onChoose,
}: {
  card: ModelCard
  canSelect: boolean
  pending: boolean
  onChoose: () => void
}) {
  const metrics = card.metrics ?? {}
  const rows = METRIC_LABELS.filter((metric) => typeof metrics[metric.key] === 'number')
  const origin = card.dataOrigin ? labelOf(DATA_ORIGINS, card.dataOrigin, '') : ''

  return (
    <article
      className={`${styles.card} ${card.active ? styles.cardActive : ''}`}
      aria-label={`Алгоритм ${labelOf(ALGORITHMS, card.algorithm)}`}
    >
      <div className={styles.cardHead}>
        <h3 className={styles.cardTitle}>{labelOf(ALGORITHMS, card.algorithm)}</h3>
        {card.active ? <Badge tone="ok">Активен</Badge> : <Badge tone="outline">Доступен</Badge>}
      </div>
      <span className={styles.cardVersion}>
        Версия: {card.version ?? '—'}
        {card.trainedAt ? ` · обучена ${new Date(card.trainedAt).toLocaleDateString('ru-RU')}` : ''}
      </span>
      <p className={styles.cardDescription}>{card.descriptionRu || 'Описание не указано.'}</p>

      {rows.length > 0 ? (
        <dl className={styles.metrics} aria-label={`Метрики ${labelOf(ALGORITHMS, card.algorithm)}`}>
          {rows.map((metric) => (
            <div key={metric.key} style={{ display: 'contents' }}>
              <dt className={styles.metricTerm}>{metric.label}</dt>
              <dd className={styles.metricValue}>{number(metrics[metric.key] as number, metric.digits)}</dd>
            </div>
          ))}
        </dl>
      ) : card.algorithm === 'RULES' ? (
        <p className={styles.noMetrics}>
          Правила без обучения: метрики качества не считаются, зато расчёт работает при недоступности ML-сервиса.
        </p>
      ) : (
        <p className={styles.noMetrics}>Метрики недоступны: ML-сервис не отвечает.</p>
      )}

      <div className={styles.cardFooter}>
        <span className="ks-xs">
          {origin ? (
            <>
              Данные обучения: {origin.toLowerCase()}
              {card.calibrated ? ' · откалибрована' : ''}
            </>
          ) : (
            'Данные обучения не указаны'
          )}
        </span>
        {card.active ? (
          <Button size="sm" variant="outline" disabled>
            Активен
          </Button>
        ) : canSelect ? (
          <Button size="sm" disabled={pending} onClick={onChoose}>
            Применить
          </Button>
        ) : (
          <span className="ks-xs">Выбор — только HR</span>
        )}
      </div>
    </article>
  )
}
