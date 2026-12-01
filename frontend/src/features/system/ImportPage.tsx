import { useMemo, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { ApiError } from '@/api/client'
import {
  downloadImportReport,
  downloadImportTemplate,
  useImportDryRun,
  useImportJob,
  useImports,
  useRunImport,
} from '@/api/hooks'
import type { ImportDryRunResult, ImportJobDto, ImportRowError } from '@/api/types'
import {
  Badge,
  Banner,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Progress,
  Skeleton,
  Stat,
  useToast,
} from '@/design/ui'
import { IMPORT_ENTITIES, formatDate, labelOf, meta, number, plural } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import { enumParam, useUrlState } from '@/shared/url'
import styles from './ImportPage.module.css'

const ENTITIES = ['employees', 'tasks', 'time_entries', 'absences'] as const

const STATUS_LABELS: Record<string, string> = {
  QUEUED: 'В очереди',
  RUNNING: 'Выполняется',
  DONE: 'Готово',
  FAILED: 'Ошибка',
}

const MAX_BYTES = 10 * 1024 * 1024
const MAX_ROWS = 50_000
const MAX_ERRORS = 50

/**
 * UX-HR-6 / S5: мастер импорта CSV из трёх шагов. Пробный прогон запускается сам после выбора файла,
 * ошибки показываются до загрузки — данные не применяются «наугад».
 */
export function ImportPage() {
  const toast = useToast()
  const { params, update } = useUrlState()
  const [searchParams] = useSearchParams()
  const entity = enumParam(params, 'entity', ENTITIES, 'employees')
  const jobId = searchParams.get('job')

  const [file, setFile] = useState<File | null>(null)
  const [dryRun, setDryRun] = useState<ImportDryRunResult | null>(null)
  const [error, setError] = useState<string | null>(null)
  const inputRef = useRef<HTMLInputElement>(null)

  const dry = useImportDryRun(entity)
  const run = useRunImport(entity)
  const job = useImportJob(jobId)
  const history = useImports(true)

  const step = jobId ? 3 : dryRun ? 2 : 1

  const reset = () => {
    setFile(null)
    setDryRun(null)
    setError(null)
    update({ job: null })
    if (inputRef.current) inputRef.current.value = ''
  }

  const chooseFile = async (chosen: File | null) => {
    setError(null)
    setDryRun(null)
    setFile(chosen)
    if (!chosen) return
    if (!/\.csv$/i.test(chosen.name)) {
      setError('Нужен файл CSV. Скачайте шаблон и заполните его — другие форматы не поддерживаются (IMPORT_INVALID_FORMAT).')
      return
    }
    if (chosen.size > MAX_BYTES) {
      setError(
        `Файл больше 10 МБ (${(chosen.size / (1024 * 1024)).toFixed(1)} МБ). Сервер отклонит такой импорт — разделите файл (IMPORT_TOO_LARGE).`,
      )
      return
    }
    try {
      const result = await dry.mutateAsync(chosen)
      setDryRun(result)
      if (result.total > MAX_ROWS) {
        setError(`В файле больше 50 000 строк (${number(result.total)}). Разделите файл на части.`)
      }
    } catch (cause) {
      setError(importErrorText(cause))
    }
  }

  const startImport = async () => {
    if (!file) return
    setError(null)
    try {
      const started = await run.mutateAsync(file)
      toast.push('Импорт поставлен в очередь', 'success')
      update({ job: started.id })
    } catch (cause) {
      setError(importErrorText(cause))
    }
  }

  return (
    <div className={styles.page}>
      <div className={styles.head}>
        <div className="ks-col" style={{ gap: 4 }}>
          <div className="ks-row" style={{ gap: 10, flexWrap: 'wrap' }}>
            <h2 className="ks-h1">Импорт данных</h2>
            <Badge tone="outline">CSV · до 10 МБ · до 50 000 строк</Badge>
          </div>
          <p className="ks-sm ks-muted">
            Мастер из трёх шагов: файл → пробный прогон → загрузка. На шаге проверки видно, сколько строк будет
            создано, обновлено и пропущено, и первые 50 ошибок с номером строки.
          </p>
        </div>
        <Button
          variant="outline"
          size="sm"
          onClick={async () => {
            try {
              await downloadImportTemplate(entity)
              toast.push('Шаблон скачивается', 'success')
            } catch (cause) {
              toast.push(errorText(cause), 'error')
            }
          }}
        >
          Скачать шаблон
        </Button>
      </div>

      <ol className={styles.steps} aria-label="Шаги импорта">
        {[
          { id: 1, label: 'Файл' },
          { id: 2, label: 'Проверка' },
          { id: 3, label: 'Загрузка' },
        ].map((item) => (
          <li
            key={item.id}
            className={`${styles.step} ${step === item.id ? styles.stepActive : ''} ${step > item.id ? styles.stepDone : ''}`}
            aria-current={step === item.id ? 'step' : undefined}
          >
            <span className={styles.stepNumber}>{step > item.id ? '✓' : item.id}</span>
            {item.label}
          </li>
        ))}
      </ol>

      <Card title="Шаг 1. Что загружаем">
        <div className={styles.formRow}>
          <label className="ks-field">
            <span className="ks-field__label">Сущность</span>
            <select
              className="ks-select"
              aria-label="Сущность импорта"
              value={entity}
              onChange={(event) => {
                reset()
                update({ entity: event.target.value === 'employees' ? null : event.target.value })
              }}
            >
              {ENTITIES.map((code) => (
                <option key={code} value={code}>
                  {meta(IMPORT_ENTITIES, code).label}
                </option>
              ))}
            </select>
          </label>

          <div className="ks-field">
            <span className="ks-field__label">Файл CSV</span>
            <div className={styles.fileRow}>
              <input
                ref={inputRef}
                id="import-file"
                className="ks-visually-hidden"
                type="file"
                accept=".csv,text/csv"
                aria-label="Файл CSV для импорта"
                onChange={(event) => void chooseFile(event.target.files?.[0] ?? null)}
              />
              <Button type="button" variant="outline" size="sm" onClick={() => inputRef.current?.click()}>
                Выбрать файл
              </Button>
              {file ? (
                <span className={styles.fileName}>
                  {file.name} · {(file.size / 1024).toFixed(0)} КБ
                </span>
              ) : (
                <span className="ks-xs">Файл не выбран</span>
              )}
            </div>
            <span className="ks-xs">Шаблон с русскими заголовками и английскими синонимами — кнопка выше.</span>
          </div>
        </div>

        <p className="ks-xs" style={{ margin: '12px 0 0' }}>
          Поддерживается UTF-8 (с BOM и без), разделитель «,» или «;» определяется автоматически, даты —{' '}
          <span className="ks-nums">2026-12-01</span> или <span className="ks-nums">01.12.2026</span>. Импорт
          идемпотентен: повторная загрузка обновляет строки по внешнему ключу, а не дублирует их.
        </p>
      </Card>

      {dry.isPending ? (
        <Card title="Шаг 2. Пробный прогон">
          <div className="ks-col" style={{ gap: 10 }} aria-busy>
            <Skeleton height={16} width={260} />
            <Skeleton height={90} />
            <span className="ks-xs">Проверяем файл — данные пока не применяются.</span>
          </div>
        </Card>
      ) : dryRun ? (
        <Card
          title="Шаг 2. Пробный прогон"
          actions={<Badge tone={dryRun.errors.length ? 'warn' : 'ok'}>{labelOf(IMPORT_ENTITIES, entity)}</Badge>}
        >
          <div className="ks-col" style={{ gap: 14 }}>
            <div className={styles.summary}>
              <Stat label="Строк в файле" value={number(dryRun.total)} />
              <Stat label="Будет создано" value={number(dryRun.created)} tone="ok" />
              <Stat label="Будет обновлено" value={number(dryRun.updated)} />
              <Stat
                label="Будет пропущено"
                value={number(dryRun.skipped)}
                tone={dryRun.skipped > 0 ? 'warn' : 'neutral'}
              />
              <Stat
                label="Ошибок"
                value={number(dryRun.errors.length)}
                tone={dryRun.errors.length > 0 ? 'danger' : 'ok'}
                hint={dryRun.errors.length > 0 ? 'Эти строки не применятся' : 'Ошибок нет'}
              />
            </div>

            {dryRun.errors.length > 0 ? (
              <ErrorTable errors={dryRun.errors} />
            ) : (
              <Banner tone="brand" title="Файл прошёл проверку">
                Ошибок не найдено. Можно загружать: валидные строки применятся, невалидные попали бы в отчёт.
              </Banner>
            )}

            <div className={styles.actions}>
              <Button variant="outline" size="sm" onClick={reset} disabled={run.isPending}>
                Выбрать другой файл
              </Button>
              <Button size="sm" loading={run.isPending} onClick={() => void startImport()}>
                Загрузить
              </Button>
            </div>
            <p className="ks-xs" style={{ margin: 0 }}>
              По умолчанию импорт не прерывается на первой ошибке: валидные строки применяются, невалидные попадают в
              отчёт.
            </p>
          </div>
        </Card>
      ) : null}

      {step === 3 ? (
        <Card title="Шаг 3. Загрузка">
          {job.isLoading ? (
            <div className="ks-col" style={{ gap: 8 }} aria-busy>
              <Skeleton height={16} width={200} />
              <Skeleton height={8} />
            </div>
          ) : job.isError ? (
            <ErrorState
              title="Не удалось получить статус импорта"
              message={errorText(job.error)}
              onRetry={() => void job.refetch()}
            />
          ) : job.data ? (
            <JobView job={job.data} />
          ) : null}
        </Card>
      ) : null}

      {error ? (
        <Banner tone="danger" title="Импорт не выполнен">
          {error}
        </Banner>
      ) : null}

      <Card title="История импортов" actions={<span className="ks-xs">кто, когда и с каким итогом</span>}>
        {history.isLoading ? (
          <Skeleton height={120} />
        ) : history.isError ? (
          history.error instanceof ApiError && history.error.status === 404 ? (
            <p className="ks-xs" style={{ margin: 0 }}>
              История появится после первого импорта.
            </p>
          ) : (
            <ErrorState
              title="Не удалось загрузить историю"
              message={errorText(history.error)}
              onRetry={() => void history.refetch()}
            />
          )
        ) : (history.data?.items ?? []).length === 0 ? (
          <EmptyState
            icon="⇪"
            title="Импортов ещё не было"
            description="Загрузите сотрудников, задачи, часы или отсутствия из CSV — каждая загрузка останется в истории с итогами и отчётом об ошибках."
          />
        ) : (
          <HistoryTable
            jobs={history.data?.items ?? []}
            activeId={jobId}
            onOpen={(id) => update({ job: id })}
          />
        )}
      </Card>
    </div>
  )
}

/* ------------------------------- Компоненты ------------------------------- */

function JobView({ job }: { job: ImportJobDto & { errors?: ImportRowError[] } }) {
  const toast = useToast()
  const processed = Number(job.createdCount ?? 0) + Number(job.updatedCount ?? 0) + Number(job.skippedCount ?? 0)
  const total = Number(job.total ?? 0)
  const percent = total > 0 ? Math.min(100, Math.round((processed / total) * 100)) : job.status === 'DONE' ? 100 : 0

  return (
    <div className="ks-col" style={{ gap: 14 }}>
      <div className={styles.job}>
        <div className="ks-row" style={{ justifyContent: 'space-between', gap: 10, flexWrap: 'wrap' }}>
          <span className="ks-sm">
            {STATUS_LABELS[job.status] ?? 'Выполняется'} · {job.fileName ?? 'файл'}
          </span>
          <span className="ks-xs ks-nums">
            {processed} из {total || '—'}
          </span>
        </div>
        <Progress
          value={percent}
          label={`Прогресс импорта: ${percent}%`}
          valueText={`${processed} из ${total || 0}`}
          tone={job.status === 'FAILED' ? 'danger' : job.status === 'DONE' ? 'ok' : 'brand'}
        />
      </div>

      <div className={styles.summary}>
        <Stat label="Создано" value={number(job.createdCount)} tone="ok" />
        <Stat label="Обновлено" value={number(job.updatedCount)} />
        <Stat label="Пропущено" value={number(job.skippedCount)} tone={job.skippedCount ? 'warn' : 'neutral'} />
        <Stat label="Ошибок" value={number(job.errorCount)} tone={job.errorCount ? 'danger' : 'ok'} />
      </div>

      {job.finishedAt ? (
        <span className="ks-xs">Завершён {formatDate(job.finishedAt, true)}.</span>
      ) : (
        <span className="ks-xs">Импорт выполняется в фоне — статус обновляется автоматически.</span>
      )}

      {job.errors && job.errors.length > 0 ? <ErrorTable errors={job.errors} /> : null}

      <div className={styles.actions}>
        {job.errorCount > 0 ? (
          <Button
            size="sm"
            variant="outline"
            onClick={async () => {
              try {
                await downloadImportReport(job.id)
              } catch (cause) {
                toast.push(errorText(cause), 'error')
              }
            }}
          >
            Скачать ошибки
          </Button>
        ) : null}
        {job.status === 'DONE' ? <Badge tone="ok">Импорт завершён</Badge> : null}
        {job.status === 'FAILED' ? <Badge tone="danger">Импорт не выполнен</Badge> : null}
      </div>
    </div>
  )
}

function ErrorTable({ errors }: { errors: ImportRowError[] }) {
  const shown = useMemo(() => errors.slice(0, MAX_ERRORS), [errors])
  return (
    <div className="ks-col" style={{ gap: 6 }}>
      <div className={`ks-table-wrap ${styles.errorTable}`}>
        <table className="ks-table ks-table--compact" aria-label="Ошибки импорта">
          <caption className="ks-visually-hidden">
            Первые {shown.length} из {errors.length} ошибок
          </caption>
          <thead>
            <tr>
              <th scope="col">Строка</th>
              <th scope="col">Колонка</th>
              <th scope="col">Причина</th>
            </tr>
          </thead>
          <tbody>
            {shown.map((error, index) => (
              <tr key={`${error.row}-${error.column ?? ''}-${index}`}>
                <td className="ks-nums">{error.row || '—'}</td>
                <td>{error.column ?? '—'}</td>
                <td className="ks-xs">{error.message}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {errors.length > MAX_ERRORS ? (
        <span className="ks-xs">
          Показаны первые {MAX_ERRORS} из {errors.length} ошибок. Полный список — в отчёте после загрузки.
        </span>
      ) : (
        <span className="ks-xs">
          {errors.length} {plural(errors.length, 'строка', 'строки', 'строк')} с ошибками — они не применятся.
        </span>
      )}
    </div>
  )
}

function HistoryTable({
  jobs,
  activeId,
  onOpen,
}: {
  jobs: ImportJobDto[]
  activeId: string | null
  onOpen: (id: string) => void
}) {
  return (
    <div className="ks-table-wrap">
      <table className="ks-table ks-table--compact" aria-label="История импортов">
        <thead>
          <tr>
            <th scope="col">Когда</th>
            <th scope="col">Сущность</th>
            <th scope="col">Файл</th>
            <th scope="col" className="ks-table__num">
              Создано
            </th>
            <th scope="col" className="ks-table__num">
              Обновлено
            </th>
            <th scope="col" className="ks-table__num">
              Пропущено
            </th>
            <th scope="col" className="ks-table__num">
              Ошибок
            </th>
            <th scope="col">Статус</th>
            <th scope="col" />
          </tr>
        </thead>
        <tbody>
          {jobs.map((job) => (
            <tr key={job.id}>
              <td className="ks-nums">{formatDate(job.createdAt, true)}</td>
              <td>{labelOf(IMPORT_ENTITIES, job.entity, 'Данные')}</td>
              <td className={styles.mono}>{job.fileName ?? '—'}</td>
              <td className="ks-table__num ks-nums">{number(job.createdCount)}</td>
              <td className="ks-table__num ks-nums">{number(job.updatedCount)}</td>
              <td className="ks-table__num ks-nums">{number(job.skippedCount)}</td>
              <td className="ks-table__num ks-nums">{number(job.errorCount)}</td>
              <td>
                <Badge
                  tone={job.status === 'DONE' ? 'ok' : job.status === 'FAILED' ? 'danger' : 'brand'}
                >
                  {STATUS_LABELS[job.status] ?? 'Выполняется'}
                </Badge>
              </td>
              <td>
                <button type="button" className={styles.linkButton} onClick={() => onOpen(job.id)}>
                  {job.id === activeId ? 'Открыт' : 'Открыть'}
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/** Понятные сообщения по кодам 6.6 (IMPORT_TOO_LARGE / IMPORT_INVALID_FORMAT). */
function importErrorText(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.code === 'IMPORT_TOO_LARGE') {
      return 'Файл больше 10 МБ или в нём больше 50 000 строк. Разделите файл на части и повторите загрузку.'
    }
    if (error.code === 'IMPORT_INVALID_FORMAT') {
      return 'Не удалось прочитать CSV: проверьте кодировку UTF-8, разделитель и даты. Шаблон можно скачать выше.'
    }
    return error.message
  }
  return errorText(error)
}
