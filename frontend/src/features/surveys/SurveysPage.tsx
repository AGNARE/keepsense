import { useMemo, useState } from 'react'
import { ApiError } from '@/api/client'
import { useAuth } from '@/app/auth'
import {
  useCurrentSurvey,
  useSaveSurveySchedule,
  useSaveSurveyTemplate,
  useSurveyResults,
  useSurveySchedule,
  useSurveyTemplate,
} from '@/api/hooks'
import type { SurveyGroupDto, SurveyScheduleDto, SurveyTemplateDto } from '@/api/types'
import {
  Badge,
  Banner,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  LinkButton,
  PageHeader,
  Progress,
  Skeleton,
  Stat,
  Tabs,
  tabIds,
  useToast,
} from '@/design/ui'
import { formatDate, number, percent, plural } from '@/shared/enums'
import { formatDateRu } from '@/shared/dates'
import { errorText } from '@/shared/errors'
import { enumParam, useUrlState } from '@/shared/url'
import styles from './SurveysPage.module.css'

const TAB_IDS = ['settings', 'results'] as const
const GROUP_BY = ['org', 'department', 'team'] as const
const BASE_ID = 'surveys'

const GROUP_BY_LABELS: Record<(typeof GROUP_BY)[number], string> = {
  org: 'По организации',
  department: 'По подразделениям',
  team: 'По командам',
}

const WEEKDAYS = ['Понедельник', 'Вторник', 'Среда', 'Четверг', 'Пятница', 'Суббота', 'Воскресенье']

/** UX-HR-9 / UX-ST-5: пульс-опрос — карточка прохождения, настройка шаблона и агрегаты. */
export function SurveysPage() {
  const { has } = useAuth()
  const { params, update } = useUrlState()
  const canManage = has('survey.manage')
  const canSeeResults = has('survey.results.read')
  const canTake = has('survey.take')

  const tabs = useMemo(() => {
    const items: { id: string; label: string }[] = []
    if (canManage) items.push({ id: 'settings', label: 'Настройка' })
    if (canSeeResults) items.push({ id: 'results', label: 'Результаты' })
    return items
  }, [canManage, canSeeResults])

  const fallbackTab = canManage ? 'settings' : 'results'
  const tabParam = enumParam(params, 'tab', TAB_IDS, fallbackTab as (typeof TAB_IDS)[number])
  const tab = tabs.some((item) => item.id === tabParam) ? tabParam : (tabs[0]?.id ?? 'results')
  const ids = tabIds(BASE_ID, tab)

  return (
    <div className={styles.page}>
      <PageHeader
        title="Опросы"
        subtitle="Короткий регулярный пульс о нагрузке, ясности задач и поддержке. Ответы не анонимные: они используются в расчёте признака «удовлетворённость», но в интерфейсе показываются только агрегаты."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Опросы' }]}
        badge={<Badge tone="outline">Пульс</Badge>}
      />

      {canTake ? <CurrentSurveyCard /> : null}

      {tabs.length > 0 ? (
        <Card tight>
          <div style={{ padding: '10px 12px 0' }}>
            <Tabs
              tabs={tabs}
              active={tab}
              baseId={BASE_ID}
              label="Разделы опросов"
              onChange={(next) => update({ tab: next === fallbackTab ? null : next })}
            />
          </div>
          <div role="tabpanel" id={ids.panel} aria-labelledby={ids.tab} tabIndex={0} style={{ padding: 16 }}>
            {tab === 'settings' && canManage ? <TemplateAndSchedule /> : null}
            {tab === 'results' && canSeeResults ? <SurveyResults /> : null}
          </div>
        </Card>
      ) : null}
    </div>
  )
}

/* ----------------------------- Карточка прохождения ----------------------------- */

function CurrentSurveyCard() {
  const survey = useCurrentSurvey()
  const current = survey.data

  return (
    <Card
      title="Пульс-опрос"
      actions={
        current?.answered ? (
          <Badge tone="ok">Ответ отправлен</Badge>
        ) : (
          <Badge tone="brand">{current ? 'Открыт' : 'Нет открытого раунда'}</Badge>
        )
      }
    >
      {survey.isLoading ? (
        <div className="ks-col" style={{ gap: 10 }} aria-busy>
          <Skeleton height={16} width="60%" />
          <Skeleton height={16} width="40%" />
          <Skeleton height={34} width={140} />
        </div>
      ) : survey.isError ? (
        <ErrorState
          title="Не удалось загрузить пульс-опрос"
          message={errorText(survey.error)}
          onRetry={() => void survey.refetch()}
        />
      ) : !current ? (
        <div className="ks-col" style={{ gap: 6 }}>
          <p className="ks-sm" style={{ margin: 0 }}>
            Сейчас открытого опроса нет.
          </p>
          <p className="ks-xs" style={{ margin: 0 }}>
            Следующий раунд появится по расписанию HR. Напоминание придёт в приложение.
          </p>
        </div>
      ) : current.answered ? (
        <div className="ks-col" style={{ gap: 6 }}>
          <p className="ks-sm" style={{ margin: 0 }}>
            Вы уже ответили в этом раунде. Изменить ответ после отправки нельзя — это защищает расчёт признака от
            подгонки.
          </p>
          <p className="ks-xs" style={{ margin: 0 }}>
            Раунд открыт до {formatDate(current.closesAt, true)}.
          </p>
        </div>
      ) : (
        <div className="ks-col" style={{ gap: 12 }}>
          <div className={styles.intro}>
            <div className="ks-col" style={{ gap: 4 }}>
              <span className="ks-micro">Вопросов</span>
              <span className="ks-nums" style={{ font: '700 20px/1.2 var(--font)' }}>
                {current.questions.length}
              </span>
              <span className="ks-xs">Шкала 1–5, одна оценка на вопрос</span>
            </div>
            <div className="ks-col" style={{ gap: 4 }}>
              <span className="ks-micro">Раунд открыт до</span>
              <span style={{ font: '700 15px/1.3 var(--font)' }}>{formatDate(current.closesAt, true)}</span>
              <span className="ks-xs">
                {current.draft ? 'Есть сохранённый черновик — можно продолжить.' : 'После отправки изменить ответ нельзя.'}
              </span>
            </div>
          </div>
          <div className={styles.actions}>
            {current.draft ? (
              <span className="ks-xs">Черновик сохранён — изменения не отправлены.</span>
            ) : null}
            <LinkButton to={`/surveys/${current.roundId}`} size="sm">
              {current.draft ? 'Продолжить' : 'Пройти'}
            </LinkButton>
          </div>
        </div>
      )}
    </Card>
  )
}

/* ------------------------- Настройка шаблона и расписания ------------------------- */

function TemplateAndSchedule() {
  const template = useSurveyTemplate()
  const schedule = useSurveySchedule()

  return (
    <div className="ks-col" style={{ gap: 18 }}>
      {template.isLoading ? (
        <div className="ks-col" style={{ gap: 10 }} aria-busy>
          <Skeleton height={18} width={220} />
          <Skeleton height={120} />
        </div>
      ) : template.isError ? (
        <ErrorState
          title="Не удалось загрузить шаблон"
          message={errorText(template.error)}
          onRetry={() => void template.refetch()}
        />
      ) : template.data ? (
        <TemplateForm initial={template.data} />
      ) : null}

      {schedule.isError ? (
        <ErrorState
          title="Не удалось загрузить расписание"
          message={errorText(schedule.error)}
          onRetry={() => void schedule.refetch()}
        />
      ) : schedule.data ? (
        <ScheduleForm initial={schedule.data} />
      ) : null}
    </div>
  )
}

function TemplateForm({ initial }: { initial: SurveyTemplateDto }) {
  const toast = useToast()
  const save = useSaveSurveyTemplate()
  const [noticeText, setNoticeText] = useState(initial.noticeText)
  const [questions, setQuestions] = useState(initial.questions.map((question) => question.text))
  const [error, setError] = useState<string | null>(null)

  const submit = async () => {
    const trimmed = questions.map((text) => text.trim())
    if (trimmed.length < 3 || trimmed.length > 5) {
      setError('В шаблоне должно быть от 3 до 5 вопросов.')
      return
    }
    if (trimmed.some((text) => text.length < 5)) {
      setError('Формулировка вопроса — не короче 5 символов.')
      return
    }
    if (noticeText.trim().length < 20 || noticeText.trim().length > 4000) {
      setError('Текст о том, как используются ответы, — от 20 до 4000 символов.')
      return
    }
    setError(null)
    try {
      await save.mutateAsync({
        noticeText: noticeText.trim(),
        questions: trimmed.map((text, index) => ({ id: initial.questions[index]?.id ?? `q${index + 1}`, text })),
      })
      toast.push('Шаблон сохранён: создана новая версия', 'success')
    } catch (cause) {
      setError(errorText(cause))
    }
  }

  return (
    <form
      className="ks-col"
      style={{ gap: 14 }}
      onSubmit={(event) => {
        event.preventDefault()
        void submit()
      }}
      noValidate
    >
      <div className="ks-row" style={{ justifyContent: 'space-between', gap: 12, flexWrap: 'wrap' }}>
        <div className="ks-col" style={{ gap: 2 }}>
          <h3 className="ks-h2" style={{ margin: 0 }}>
            Шаблон и текст о данных
          </h3>
          <span className="ks-xs">Версия шаблона: {initial.version}</span>
        </div>
        <Badge tone="outline">
          {questions.length} {plural(questions.length, 'вопрос', 'вопроса', 'вопросов')}
        </Badge>
      </div>

      <div className={styles.questionsEditor}>
        {questions.map((question, index) => (
          <div key={index} className={styles.questionRow}>
            <Field label={`Вопрос ${index + 1}`} htmlFor={`survey-question-${index}`}>
              <input
                id={`survey-question-${index}`}
                className="ks-input"
                value={question}
                maxLength={300}
                onChange={(event) =>
                  setQuestions((current) => current.map((item, itemIndex) => (itemIndex === index ? event.target.value : item)))
                }
              />
            </Field>
            <Button
              type="button"
              variant="ghost"
              size="sm"
              aria-label={`Удалить вопрос ${index + 1}`}
              disabled={questions.length <= 3}
              onClick={() => setQuestions((current) => current.filter((_, itemIndex) => itemIndex !== index))}
            >
              ✕
            </Button>
          </div>
        ))}
      </div>

      <div className="ks-row">
        <Button
          type="button"
          variant="outline"
          size="sm"
          disabled={questions.length >= 5}
          onClick={() => setQuestions((current) => [...current, ''])}
        >
          Добавить вопрос
        </Button>
        <span className="ks-xs">От 3 до 5 вопросов — так пульс остаётся коротким.</span>
      </div>

      <Field
        label="Текст о том, как используются ответы"
        htmlFor="survey-notice"
        hint="Показывается сотруднику перед первым прохождением (FR-SRV-5). Опроc не анонимный — скажите об этом прямо."
      >
        <textarea
          id="survey-notice"
          className="ks-textarea"
          rows={4}
          maxLength={4000}
          value={noticeText}
          onChange={(event) => setNoticeText(event.target.value)}
        />
      </Field>

      {error ? (
        <div className="ks-banner ks-banner--danger" role="alert">
          {error}
        </div>
      ) : null}

      <div className={styles.actions}>
        <Button type="submit" size="sm" loading={save.isPending}>
          Сохранить шаблон
        </Button>
      </div>
    </form>
  )
}

function ScheduleForm({ initial }: { initial: SurveyScheduleDto }) {
  const toast = useToast()
  const save = useSaveSurveySchedule()
  const [frequency, setFrequency] = useState<SurveyScheduleDto['frequency']>(initial.frequency)
  const [weekday, setWeekday] = useState(initial.weekday)
  const [windowDays, setWindowDays] = useState(initial.windowDays)
  const [enabled, setEnabled] = useState(initial.enabled)
  const [error, setError] = useState<string | null>(null)

  const submit = async () => {
    if (!Number.isInteger(windowDays) || windowDays < 1 || windowDays > 14) {
      setError('Окно ответа — целое число дней от 1 до 14.')
      return
    }
    setError(null)
    try {
      await save.mutateAsync({ frequency, weekday, windowDays, enabled })
      toast.push('Расписание сохранено', 'success')
    } catch (cause) {
      setError(errorText(cause))
    }
  }

  return (
    <form
      className="ks-col"
      style={{ gap: 14 }}
      onSubmit={(event) => {
        event.preventDefault()
        void submit()
      }}
      noValidate
    >
      <div className="ks-col" style={{ gap: 2 }}>
        <h3 className="ks-h2" style={{ margin: 0 }}>
          Расписание
        </h3>
        <span className="ks-xs">Планировщик создаёт раунд и рассылает уведомления всем активным сотрудникам.</span>
      </div>

      <div className={styles.scheduleRow}>
        <Field label="Периодичность" htmlFor="survey-frequency">
          <select
            id="survey-frequency"
            className="ks-select"
            value={frequency}
            onChange={(event) => setFrequency(event.target.value as SurveyScheduleDto['frequency'])}
          >
            <option value="WEEKLY">Каждую неделю</option>
            <option value="BIWEEKLY">Раз в две недели</option>
            <option value="MONTHLY">Раз в месяц</option>
          </select>
        </Field>

        <Field label="День недели" htmlFor="survey-weekday">
          <select
            id="survey-weekday"
            className="ks-select"
            value={weekday}
            onChange={(event) => setWeekday(Number(event.target.value))}
          >
            {WEEKDAYS.map((label, index) => (
              <option key={label} value={index + 1}>
                {label}
              </option>
            ))}
          </select>
        </Field>

        <Field label="Окно ответа, дней" htmlFor="survey-window" error={error ?? undefined}>
          <input
            id="survey-window"
            className="ks-input"
            type="number"
            min={1}
            max={14}
            value={windowDays}
            onChange={(event) => setWindowDays(Number(event.target.value))}
          />
        </Field>
      </div>

      <label className="ks-row" style={{ gap: 8, alignItems: 'center' }}>
        <input type="checkbox" checked={enabled} onChange={(event) => setEnabled(event.target.checked)} />
        <span className="ks-sm">Рассылать автоматически по расписанию</span>
      </label>

      {error ? (
        <div className="ks-banner ks-banner--danger" role="alert">
          {error}
        </div>
      ) : null}

      <div className={styles.actions}>
        <Button type="submit" size="sm" loading={save.isPending}>
          Сохранить расписание
        </Button>
      </div>
    </form>
  )
}

/* --------------------------------- Результаты --------------------------------- */

function SurveyResults() {
  const { params, update } = useUrlState()
  const groupBy = enumParam(params, 'groupBy', GROUP_BY, 'org')
  const results = useSurveyResults({ groupBy })

  const forbidden = results.isError && results.error instanceof ApiError && results.error.status === 403
  const unavailable = results.isError && results.error instanceof ApiError && results.error.status === 404
  const data = results.data
  const groups = data?.groups ?? []
  const hidden = data?.hidden ?? []

  return (
    <div className="ks-col" style={{ gap: 14 }}>
      <div className="ks-row" style={{ justifyContent: 'space-between', gap: 12, flexWrap: 'wrap' }}>
        <div className="ks-col" style={{ gap: 2 }}>
          <h3 className="ks-h2" style={{ margin: 0 }}>
            Результаты
          </h3>
          <span className="ks-xs">
            {data?.opensAt ? `Раунд от ${formatDate(data.opensAt)}` : 'Последний доступный раунд'} · агрегаты по группам
          </span>
        </div>
        <div className="ks-row" style={{ gap: 8 }}>
          <label className="ks-xs" htmlFor="survey-group-by">
            Группировка
          </label>
          <select
            id="survey-group-by"
            className="ks-select"
            style={{ width: 190 }}
            value={groupBy}
            onChange={(event) => update({ groupBy: event.target.value === 'org' ? null : event.target.value })}
          >
            {GROUP_BY.map((value) => (
              <option key={value} value={value}>
                {GROUP_BY_LABELS[value]}
              </option>
            ))}
          </select>
        </div>
      </div>

      {results.isLoading ? (
        <div className="ks-col" style={{ gap: 10 }} aria-busy>
          <Skeleton height={90} />
          <Skeleton height={90} />
        </div>
      ) : forbidden ? (
        <Banner tone="warn" title="Агрегат скрыт">
          {hiddenExplanation(results.error, data?.minGroupSize)}
        </Banner>
      ) : unavailable ? (
        <EmptyState
          icon="☺"
          title="Результатов пока нет"
          description="Сервер не отдаёт агрегаты по этому раунду. Как только наберётся достаточная группа ответивших, здесь появятся индексы и динамика."
        />
      ) : results.isError ? (
        <ErrorState
          title="Не удалось загрузить результаты"
          message={errorText(results.error)}
          onRetry={() => void results.refetch()}
        />
      ) : !data || (groups.length === 0 && hidden.length === 0) ? (
        <EmptyState
          icon="☺"
          title="Пока никто не ответил"
          description="Агрегаты появятся после ответов. Пока ответивших нет, показывать нечего — значения не выдумываются."
        />
      ) : (
        <>
          {groups.length === 0 ? (
            <p className="ks-xs" style={{ margin: 0 }}>
              Ни одна группа не прошла порог размера — агрегаты скрыты, чтобы нельзя было узнать ответы конкретных
              людей.
            </p>
          ) : (
            <div className={styles.groupList}>
              {groups.map((group) => (
                <GroupCard key={group.id ?? group.name} group={group} />
              ))}
            </div>
          )}

          {hidden.length > 0 ? (
            <Banner tone="warn" title={`Скрыто групп: ${hidden.length}`}>
              <ul className={styles.hiddenList}>
                {hidden.map((item) => (
                  <li key={item.name}>
                    <strong>{item.name}</strong> — {item.reason}
                  </li>
                ))}
              </ul>
            </Banner>
          ) : null}

          <p className="ks-xs" style={{ margin: 0 }}>
            Индивидуальные ответы в интерфейсе не показываются (BR-PRIV-3): только средние по группе. Порог размера
            группы — {data?.minGroupSize ?? '—'}{' '}
            {data?.minGroupSize
              ? plural(data.minGroupSize, 'человек', 'человека', 'человек')
              : ''}
            .
          </p>
        </>
      )}
    </div>
  )
}

function GroupCard({ group }: { group: SurveyGroupDto }) {
  const dynamics = group.dynamics ?? []
  return (
    <div className={styles.group}>
      <div className={styles.groupHead}>
        <strong style={{ fontSize: 14 }}>{group.name}</strong>
        <span className="ks-xs ks-nums">
          ответили {group.respondents} из {group.invited}
        </span>
      </div>

      <div className={styles.groupStats}>
        <Stat
          label="Средний индекс"
          value={group.averageIndex === null || group.averageIndex === undefined ? '—' : number(group.averageIndex, 2)}
          hint="Среднее по шкале 1–5"
        />
        <Stat
          label="Доля ответивших"
          value={percent(group.responseRate)}
          hint={group.invited > 0 ? `${group.respondents} из ${group.invited}` : 'Приглашённых не было'}
        />
        <div className="ks-col" style={{ gap: 6, justifyContent: 'center' }}>
          <span className="ks-micro">Отклик</span>
          <Progress
            value={(group.responseRate ?? 0) * 100}
            label={`Доля ответивших: ${percent(group.responseRate)}`}
            valueText={`${group.respondents} из ${group.invited}`}
            tone={(group.responseRate ?? 0) >= 0.6 ? 'ok' : 'warn'}
            height={7}
          />
        </div>
      </div>

      {group.questions && group.questions.length > 0 ? (
        <div className="ks-col" style={{ gap: 4 }}>
          {group.questions.map((question, index) => (
            <div key={question.questionId} className="ks-row" style={{ justifyContent: 'space-between', gap: 10 }}>
              <span className="ks-xs">{question.text ?? `Вопрос ${index + 1}`}</span>
              <span className="ks-xs ks-nums">{question.average === null ? '—' : number(question.average, 2)}</span>
            </div>
          ))}
        </div>
      ) : null}

      {dynamics.length > 0 ? (
        <div className={styles.dynamics}>
          <span className="ks-micro">Динамика:</span>
          {dynamics.slice(-6).map((point, index) => (
            <span key={`${point.roundId ?? index}`} className={styles.dynamicPoint}>
              <span>{point.opensAt ? formatDateRu(point.opensAt, 'd MMM') : '—'}</span>
              <span className="ks-nums">{point.averageIndex === null ? '—' : number(point.averageIndex, 2)}</span>
            </span>
          ))}
        </div>
      ) : (
        <span className="ks-xs">Динамики пока нет — это первый раунд с ответами.</span>
      )}
    </div>
  )
}

/** Порог группы берём из текста ошибки сервера («…меньше порога 5»), иначе показываем без числа. */
function hiddenExplanation(error: unknown, minGroupSize?: number): string {
  if (error instanceof ApiError && error.detail) {
    return error.detail
  }
  return minGroupSize
    ? `Агрегат скрыт: в группе меньше ${minGroupSize} человек.`
    : 'Агрегат скрыт: в группе меньше порога. Покажите агрегаты, когда ответивших станет больше.'
}
