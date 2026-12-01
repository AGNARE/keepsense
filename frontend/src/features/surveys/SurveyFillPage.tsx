import { useMemo, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { ApiError } from '@/api/client'
import { useCurrentSurvey, useSubmitSurvey } from '@/api/hooks'
import type { SurveyCurrentDto } from '@/api/types'
import {
  Banner,
  Button,
  Card,
  EmptyState,
  ErrorState,
  LinkButton,
  PageHeader,
  Skeleton,
  useToast,
} from '@/design/ui'
import { formatDate } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import styles from './SurveysPage.module.css'

const SCALE = [1, 2, 3, 4, 5] as const

/**
 * UX-ST-5 / S7: прохождение пульса по постоянной ссылке `/surveys/{roundId}` (FR-SRV-4).
 * До первого прохождения — текст о том, как используются ответы; после отправки изменить нельзя.
 */
export function SurveyFillPage() {
  const { roundId } = useParams<{ roundId: string }>()
  const survey = useCurrentSurvey()
  const current = survey.data

  const mismatch = Boolean(roundId && current && current.roundId !== roundId)

  return (
    <div className={styles.page}>
      <PageHeader
        title="Пульс-опрос"
        subtitle="Короткий опрос о нагрузке, ясности задач и поддержке руководителя. Занимает меньше минуты."
        crumbs={[
          { label: 'Главная', to: '/' },
          { label: 'Опросы', to: '/surveys' },
          { label: 'Прохождение' },
        ]}
      />

      {survey.isLoading ? (
        <Card>
          <div className="ks-col" style={{ gap: 12 }} aria-busy>
            <Skeleton height={20} width={260} />
            <Skeleton height={14} width="80%" />
            <Skeleton height={120} />
          </div>
        </Card>
      ) : survey.isError ? (
        <Card>
          <ErrorState
            title="Не удалось загрузить опрос"
            message={errorText(survey.error)}
            onRetry={() => void survey.refetch()}
          />
        </Card>
      ) : !current || mismatch ? (
        <Card>
          <EmptyState
            icon="☺"
            title="Раунд закрыт или недоступен"
            description="Открытого опроса с таким адресом нет: раунд мог закончиться. Ссылка на прохождение всегда ведёт на актуальный раунд."
            action={
              <LinkButton to="/surveys" variant="outline" size="sm">
                К опросам
              </LinkButton>
            }
          />
        </Card>
      ) : (
        <>
          <Banner tone="brand" title="Как используются ответы">
            <span>
              {current.noticeText || 'Ответы используются только для расчёта признака «удовлетворённость» и агрегированных показателей.'}
            </span>
          </Banner>
          <p className="ks-xs" style={{ margin: 0 }}>
            Руководителю и HR показываются только средние по группе, а не ваши отдельные ответы (BR-PRIV-3).{' '}
            <Link to="/me/data">Что видно обо мне</Link>
          </p>

          {current.answered ? (
            <AnsweredView current={current} />
          ) : (
            <FillForm current={current} />
          )}
        </>
      )}
    </div>
  )
}

function AnsweredView({ current }: { current: SurveyCurrentDto }) {
  const chosen = useMemo(() => {
    const map = new Map<string, number>()
    current.answers.forEach((answer) => map.set(answer.questionId, answer.value))
    return map
  }, [current.answers])

  return (
    <Card title="Ответ отправлен" actions={<span className="ks-xs">изменить нельзя</span>}>
      <div className="ks-col" style={{ gap: 12 }}>
        <p className="ks-sm" style={{ margin: 0 }}>
          Вы уже ответили в этом раунде. Повторная отправка запрещена, а изменить ответ после отправки нельзя — так
          расчёт признака остаётся честным.
        </p>
        <ol className={styles.questionList}>
          {current.questions.map((question, index) => (
            <li key={question.id}>
              <div className="ks-row" style={{ justifyContent: 'space-between', gap: 12 }}>
                <span className="ks-sm">
                  {index + 1}. {question.text}
                </span>
                <span className="ks-badge ks-badge--outline ks-nums">{chosen.get(question.id) ?? '—'}</span>
              </div>
            </li>
          ))}
        </ol>
        <div>
          <LinkButton to="/surveys" variant="outline" size="sm">
            К опросам
          </LinkButton>
        </div>
      </div>
    </Card>
  )
}

function FillForm({ current }: { current: SurveyCurrentDto }) {
  const toast = useToast()
  const submit = useSubmitSurvey(current.roundId)
  const [answers, setAnswers] = useState<Record<string, number>>(() => {
    const initial: Record<string, number> = {}
    current.answers.forEach((answer) => {
      initial[answer.questionId] = answer.value
    })
    return initial
  })
  const [error, setError] = useState<string | null>(null)
  const [sent, setSent] = useState(false)

  const answeredCount = current.questions.filter((question) => answers[question.id] !== undefined).length
  const allAnswered = answeredCount === current.questions.length

  const send = async (draft: boolean) => {
    if (!draft && !allAnswered) {
      setError('Ответьте на все вопросы — иначе расчёт признака будет неполным.')
      return
    }
    setError(null)
    try {
      await submit.mutateAsync({
        draft,
        answers: current.questions
          .filter((question) => answers[question.id] !== undefined)
          .map((question) => ({ questionId: question.id, value: answers[question.id] as number })),
      })
      if (draft) {
        toast.push('Черновик сохранён — можно вернуться позже', 'success')
      } else {
        setSent(true)
        toast.push('Спасибо! Ответ отправлен', 'success')
      }
    } catch (cause) {
      if (cause instanceof ApiError && cause.code === 'ALREADY_ANSWERED') {
        setError('Вы уже отправили ответ в этом раунде. Изменить его нельзя — повторная отправка запрещена.')
        return
      }
      setError(errorText(cause))
    }
  }

  if (sent) {
    return (
      <Card title="Спасибо, ответ отправлен">
        <div className="ks-col" style={{ gap: 10 }}>
          <p className="ks-sm" style={{ margin: 0 }}>
            Ответ сохранён и участвует в расчёте признака «удовлетворённость». Изменить его после отправки нельзя.
          </p>
          <div className="ks-row" style={{ gap: 10 }}>
            <LinkButton to="/surveys" variant="outline" size="sm">
              К опросам
            </LinkButton>
            <LinkButton to="/" size="sm">
              В «Мою очередь»
            </LinkButton>
          </div>
        </div>
      </Card>
    )
  }

  return (
    <Card
      title="Оцените утверждения"
      actions={
        <span className="ks-xs ks-nums">
          {answeredCount} из {current.questions.length}
        </span>
      }
      footer={
        <div className={styles.actions}>
          <span className="ks-xs" style={{ marginRight: 'auto' }}>
            1 — совсем не согласен, 5 — полностью согласен
          </span>
          <Button variant="outline" size="sm" loading={submit.isPending} onClick={() => void send(true)}>
            Сохранить черновик
          </Button>
          <Button size="sm" loading={submit.isPending} disabled={!allAnswered} onClick={() => void send(false)}>
            Отправить
          </Button>
        </div>
      }
    >
      <form
        className="ks-col"
        style={{ gap: 18 }}
        noValidate
        onSubmit={(event) => {
          event.preventDefault()
          void send(false)
        }}
      >
        <ol className={styles.questionList}>
          {current.questions.map((question, index) => (
            <li key={question.id}>
              <fieldset className={styles.question}>
                <legend className={styles.questionLegend}>
                  {index + 1}. {question.text}
                </legend>
                <div className={styles.scale} role="radiogroup" aria-label={question.text}>
                  {SCALE.map((value) => (
                    <button
                      key={value}
                      type="button"
                      role="radio"
                      aria-checked={answers[question.id] === value}
                      aria-label={String(value)}
                      className={styles.scaleOption}
                      onClick={() => setAnswers((previous) => ({ ...previous, [question.id]: value }))}
                    >
                      {value}
                    </button>
                  ))}
                </div>
              </fieldset>
            </li>
          ))}
        </ol>

        {error ? (
          <div className="ks-banner ks-banner--danger" role="alert">
            {error}
          </div>
        ) : null}

        <p className="ks-xs" style={{ margin: 0 }}>
          Отправка окончательна: после неё ответ изменить нельзя. Раунд открыт до{' '}
          {formatDate(current.closesAt, true)}.
        </p>
      </form>
    </Card>
  )
}
