import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useId,
  useMemo,
  useRef,
  useState,
  type ButtonHTMLAttributes,
  type KeyboardEvent,
  type ReactNode,
} from 'react'
import * as Dialog from '@radix-ui/react-dialog'
import { Link } from 'react-router-dom'
import clsx from 'clsx'

/* ------------------------------- Button ------------------------------- */

type ButtonVariant = 'primary' | 'outline' | 'ghost' | 'danger'
type ButtonSize = 'sm' | 'md' | 'lg'

export function Button({
  variant = 'primary',
  size = 'md',
  loading = false,
  block = false,
  className,
  children,
  disabled,
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: ButtonVariant
  size?: ButtonSize
  loading?: boolean
  block?: boolean
}) {
  return (
    <button
      className={clsx(
        'ks-btn',
        variant !== 'primary' && `ks-btn--${variant}`,
        size !== 'md' && `ks-btn--${size}`,
        block && 'ks-btn--block',
        className,
      )}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      {...rest}
    >
      {loading ? <span className="ks-btn__spinner" aria-hidden /> : null}
      {children}
    </button>
  )
}

/** Ссылка, выглядящая кнопкой: навигация остаётся ссылкой (клавиатура, «открыть в новой вкладке»). */
export function LinkButton({
  to,
  variant = 'primary',
  size = 'md',
  children,
  className,
}: {
  to: string
  variant?: ButtonVariant
  size?: ButtonSize
  children: ReactNode
  className?: string
}) {
  return (
    <Link
      to={to}
      className={clsx(
        'ks-btn',
        variant !== 'primary' && `ks-btn--${variant}`,
        size !== 'md' && `ks-btn--${size}`,
        className,
      )}
    >
      {children}
    </Link>
  )
}

/* -------------------------------- Badge -------------------------------- */
type BadgeTone = 'neutral' | 'ok' | 'warn' | 'danger' | 'brand' | 'ai' | 'outline'

export function Badge({ tone = 'neutral', children, title }: { tone?: BadgeTone; children: ReactNode; title?: string }) {
  return (
    <span className={clsx('ks-badge', tone !== 'neutral' && `ks-badge--${tone}`)} title={title}>
      {children}
    </span>
  )
}

export function AiBadge() {
  return (
    <Badge tone="ai" title="Получено моделью или правилами, не человеком">
      AI
    </Badge>
  )
}

/* -------------------------------- Card --------------------------------- */

export function Card({
  title,
  actions,
  children,
  footer,
  className,
  tight,
}: {
  title?: ReactNode
  actions?: ReactNode
  children: ReactNode
  footer?: ReactNode
  className?: string
  tight?: boolean
}) {
  return (
    <section className={clsx('ks-card', className)}>
      {title || actions ? (
        <header className="ks-card__head">
          <h2 className="ks-h2">{title}</h2>
          {actions ? <div className="ks-row">{actions}</div> : null}
        </header>
      ) : null}
      <div className={clsx('ks-card__body', tight && 'ks-card__body--tight')}>{children}</div>
      {footer ? <footer className="ks-card__foot">{footer}</footer> : null}
    </section>
  )
}

/* -------------------------------- Fields -------------------------------- */

export function Field({
  label,
  required,
  error,
  hint,
  htmlFor,
  children,
}: {
  label: string
  required?: boolean
  error?: string
  hint?: ReactNode
  htmlFor?: string
  children: ReactNode
}) {
  return (
    <div className="ks-field">
      <label className="ks-field__label" htmlFor={htmlFor}>
        {label}
        {required ? <span className="ks-field__req">обязательно</span> : null}
      </label>
      {children}
      {error ? (
        <span className="ks-field__error" role="alert">
          <span aria-hidden>!</span>
          {error}
        </span>
      ) : hint ? (
        <span className="ks-field__hint">{hint}</span>
      ) : null}
    </div>
  )
}

/* ------------------------------ Empty/Error ----------------------------- */

export function ErrorState({
  title = 'Не удалось загрузить данные',
  message,
  onRetry,
  retryLabel = 'Повторить',
}: {
  title?: string
  message?: ReactNode
  onRetry?: () => void
  retryLabel?: string
}) {
  return (
    <div className="ks-empty" role="alert">
      <div className="ks-empty__icon ks-empty__icon--danger" aria-hidden>
        !
      </div>
      <div className="ks-h2">{title}</div>
      <div className="ks-xs">{message ?? 'Сервис не ответил. Проверьте соединение и попробуйте ещё раз.'}</div>
      {onRetry ? (
        <Button variant="outline" size="sm" onClick={onRetry} style={{ marginTop: 6 }}>
          {retryLabel}
        </Button>
      ) : null}
    </div>
  )
}

export function Segmented({
  items,
  value,
  onChange,
  label,
}: {
  items: { id: string; label: string; count?: number }[]
  value: string
  onChange: (id: string) => void
  label: string
}) {
  return (
    <div className="ks-segmented" role="group" aria-label={label}>
      {items.map((item) => (
        <button
          key={item.id}
          type="button"
          className="ks-segmented__item"
          aria-pressed={value === item.id}
          onClick={() => onChange(item.id)}
        >
          {item.label}
          {typeof item.count === 'number' ? <span className="ks-segmented__count ks-nums">{item.count}</span> : null}
        </button>
      ))}
    </div>
  )
}

export function EmptyState({
  title,
  description,
  action,
  icon = '✓',
}: {
  title: string
  description?: ReactNode
  action?: ReactNode
  icon?: ReactNode
}) {
  return (
    <div className="ks-empty">
      <div className="ks-empty__icon" aria-hidden>
        {icon}
      </div>
      <div className="ks-h2">{title}</div>
      {description ? <div className="ks-xs">{description}</div> : null}
      {action}
    </div>
  )
}

export function Skeleton({ height = 16, width = '100%', radius = 8 }: { height?: number; width?: number | string; radius?: number }) {
  return <div className="ks-skeleton" style={{ height, width, borderRadius: radius }} aria-hidden />
}

export function TableSkeleton({ rows = 5 }: { rows?: number }) {
  return (
    <div className="ks-col" style={{ gap: 10, padding: 8 }} aria-busy>
      {Array.from({ length: rows }).map((_, index) => (
        <Skeleton key={index} height={34} />
      ))}
    </div>
  )
}

/* -------------------------------- Toasts -------------------------------- */

type Toast = { id: number; message: string; tone: 'info' | 'success' | 'error' }
type ToastContextValue = { push: (message: string, tone?: Toast['tone']) => void }

const ToastContext = createContext<ToastContextValue | null>(null)

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<Toast[]>([])
  const counter = useRef(0)

  const push = useCallback((message: string, tone: Toast['tone'] = 'info') => {
    const id = ++counter.current
    setToasts((current) => [...current, { id, message, tone }])
    window.setTimeout(() => {
      setToasts((current) => current.filter((toast) => toast.id !== id))
    }, tone === 'error' ? 8000 : 4000)
  }, [])

  const value = useMemo(() => ({ push }), [push])

  return (
    <ToastContext.Provider value={value}>
      {children}
      <div className="ks-toasts" role="status" aria-live="polite">
        {toasts.map((toast) => (
          <div key={toast.id} className={clsx('ks-toast', toast.tone !== 'info' && `ks-toast--${toast.tone}`)}>
            {toast.message}
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  )
}

export function useToast(): ToastContextValue {
  const context = useContext(ToastContext)
  if (!context) {
    throw new Error('useToast должен использоваться внутри ToastProvider')
  }
  return context
}

/* -------------------------------- Modal -------------------------------- */

export function Modal({
  open,
  onClose,
  title,
  description,
  children,
  footer,
  variant = 'dialog',
}: {
  open: boolean
  onClose: () => void
  title: string
  description?: string
  children?: ReactNode
  footer?: ReactNode
  variant?: 'dialog' | 'drawer'
}) {
  return (
    <Dialog.Root open={open} onOpenChange={(next) => (next ? undefined : onClose())}>
      <Dialog.Portal>
        <Dialog.Overlay className="ks-overlay" />
        <Dialog.Content className={variant === 'drawer' ? 'ks-drawer' : 'ks-dialog'}>
          <div className="ks-dialog__head">
            <div>
              <Dialog.Title className="ks-h1" style={{ fontSize: 20 }}>
                {title}
              </Dialog.Title>
              {description ? (
                <Dialog.Description className="ks-xs" style={{ marginTop: 4 }}>
                  {description}
                </Dialog.Description>
              ) : null}
            </div>
            <Dialog.Close asChild>
              <Button variant="ghost" size="sm" aria-label="Закрыть">
                ✕
              </Button>
            </Dialog.Close>
          </div>
          <div className="ks-dialog__body">{children}</div>
          {footer ? <div className="ks-dialog__foot">{footer}</div> : null}
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  )
}

/* -------------------------------- Tabs --------------------------------- */

export function tabIds(baseId: string, tabIdValue: string): { tab: string; panel: string } {
  return { tab: `${baseId}-tab-${tabIdValue}`, panel: `${baseId}-panel-${tabIdValue}` }
}

export function Tabs({
  tabs,
  active,
  onChange,
  baseId,
  label = 'Вкладки',
}: {
  tabs: { id: string; label: string; count?: number }[]
  active: string
  onChange: (id: string) => void
  baseId?: string
  label?: string
}) {
  const generated = useId()
  const prefix = baseId ?? generated
  const buttons = useRef<Record<string, HTMLButtonElement | null>>({})

  const focusTab = (id: string) => {
    onChange(id)
    buttons.current[id]?.focus()
  }

  const handleKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    const index = tabs.findIndex((tab) => tab.id === active)
    if (index < 0) return
    if (event.key === 'ArrowRight' || event.key === 'ArrowLeft') {
      event.preventDefault()
      const delta = event.key === 'ArrowRight' ? 1 : -1
      const next = tabs[(index + delta + tabs.length) % tabs.length]
      if (next) focusTab(next.id)
    }
    if (event.key === 'Home') {
      event.preventDefault()
      const first = tabs[0]
      if (first) focusTab(first.id)
    }
    if (event.key === 'End') {
      event.preventDefault()
      const last = tabs[tabs.length - 1]
      if (last) focusTab(last.id)
    }
  }

  return (
    <div className="ks-tabs" role="tablist" aria-label={label} onKeyDown={handleKeyDown}>
      {tabs.map((tab) => {
        const ids = tabIds(prefix, tab.id)
        return (
          <button
            key={tab.id}
            ref={(node) => {
              buttons.current[tab.id] = node
            }}
            type="button"
            role="tab"
            id={ids.tab}
            className="ks-tab"
            aria-selected={active === tab.id}
            aria-controls={ids.panel}
            tabIndex={active === tab.id ? 0 : -1}
            onClick={() => onChange(tab.id)}
          >
            {tab.label}
            {typeof tab.count === 'number' ? <span className="ks-tab__count ks-nums">{tab.count}</span> : null}
          </button>
        )
      })}
    </div>
  )
}

/* ------------------------------- Crumbs -------------------------------- */

export function Breadcrumbs({ items }: { items: { label: string; to?: string }[] }) {
  return (
    <nav className="ks-crumbs" aria-label="Хлебные крошки">
      {items.map((item, index) => (
        <span key={`${item.label}-${index}`} className="ks-row" style={{ gap: 6 }}>
          {index > 0 ? (
            <span className="ks-crumbs__sep" aria-hidden>
              /
            </span>
          ) : null}
          {item.to ? (
            <Link to={item.to}>{item.label}</Link>
          ) : (
            <span className="ks-crumbs__current">{item.label}</span>
          )}
        </span>
      ))}
    </nav>
  )
}

/* ----------------------------- Page header ----------------------------- */

export function PageHeader({
  title,
  subtitle,
  actions,
  crumbs,
  badge,
}: {
  title: string
  subtitle?: ReactNode
  actions?: ReactNode
  crumbs?: { label: string; to?: string }[]
  badge?: ReactNode
}) {
  return (
    <div className="ks-col" style={{ gap: 10 }}>
      {crumbs ? <Breadcrumbs items={crumbs} /> : null}
      <div className="ks-row" style={{ justifyContent: 'space-between', alignItems: 'flex-start', gap: 16 }}>
        <div className="ks-col" style={{ gap: 4 }}>
          <div className="ks-row" style={{ gap: 10 }}>
            <h1 className="ks-hero" style={{ fontSize: 26 }}>
              {title}
            </h1>
            {badge}
          </div>
          {subtitle ? <p className="ks-sm ks-muted">{subtitle}</p> : null}
        </div>
        {actions ? <div className="ks-row">{actions}</div> : null}
      </div>
    </div>
  )
}

/* ------------------------------ Stat card ------------------------------ */

export function Stat({
  label,
  value,
  hint,
  tone = 'neutral',
}: {
  label: string
  value: ReactNode
  hint?: ReactNode
  tone?: BadgeTone
}) {
  return (
    <div className="ks-card ks-card__body" style={{ padding: 14 }}>
      <div className="ks-micro">{label}</div>
      <div
        className="ks-nums"
        style={{
          font: '700 22px/1.2 var(--font)',
          marginTop: 6,
          color:
            tone === 'danger'
              ? 'var(--danger)'
              : tone === 'warn'
                ? 'var(--warn)'
                : tone === 'ok'
                  ? 'var(--ok)'
                  : 'var(--ink)',
        }}
      >
        {value}
      </div>
      {hint ? <div className="ks-xs" style={{ marginTop: 4 }}>{hint}</div> : null}
    </div>
  )
}

/* --------------------------- Accessible dialog -------------------------- */

export function useConfirm() {
  const [state, setState] = useState<{
    open: boolean
    title: string
    description?: string
    confirmLabel?: string
    onConfirm?: () => void
    onCancel?: () => void
    danger?: boolean
  }>({ open: false, title: '' })

  const confirm = useCallback(
    (options: {
      title: string
      description?: string
      confirmLabel?: string
      onConfirm: () => void
      onCancel?: () => void
      danger?: boolean
    }) => {
      setState({ open: true, ...options })
    },
    [],
  )

  const cancelHandler = state.onCancel
  const close = useCallback(() => {
    cancelHandler?.()
    setState((current) => ({ ...current, open: false }))
  }, [cancelHandler])

  const node = (
    <Modal
      open={state.open}
      onClose={close}
      title={state.title}
      description={state.description}
      footer={
        <>
          <Button variant="outline" onClick={close}>
            Отмена
          </Button>
          <Button
            variant={state.danger ? 'danger' : 'primary'}
            onClick={() => {
              state.onConfirm?.()
              setState((current) => ({ ...current, open: false }))
            }}
          >
            {state.confirmLabel ?? 'Подтвердить'}
          </Button>
        </>
      }
    />
  )

  return { confirm, node }
}

/* --------------------------- Deltas and progress ------------------------- */

/**
 * Дельта с направлением. Для риска `positiveIsGood={false}`: рост балла — плохо (ТЗ 10.3).
 * Цвет дублируется стрелкой и знаком — не только цветом (WCAG 1.4.1).
 */
export function Trend({
  value,
  positiveIsGood = true,
  digits = 0,
  suffix = '',
  label,
}: {
  value: number | null | undefined
  positiveIsGood?: boolean
  digits?: number
  suffix?: string
  label?: string
}) {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return (
      <span className="ks-trend ks-trend--flat" title="Нет данных для сравнения">
        —
      </span>
    )
  }
  const rounded = Number(value.toFixed(digits))
  const flat = rounded === 0
  const good = positiveIsGood ? rounded > 0 : rounded < 0
  const arrow = flat ? '→' : rounded > 0 ? '▲' : '▼'
  const text = `${rounded > 0 ? '+' : rounded < 0 ? '−' : ''}${Math.abs(rounded).toLocaleString('ru-RU', {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  })}${suffix}`
  return (
    <span
      className={clsx('ks-trend', flat ? 'ks-trend--flat' : good ? 'ks-trend--good' : 'ks-trend--bad')}
      title={label}
    >
      <span aria-hidden>{arrow}</span>
      <span>{text}</span>
    </span>
  )
}

export function Progress({
  value,
  max = 100,
  label,
  tone = 'brand',
  valueText,
  height = 8,
}: {
  value: number
  max?: number
  label: string
  tone?: 'brand' | 'ok' | 'warn' | 'danger'
  valueText?: string
  height?: number
}) {
  const safeMax = max > 0 ? max : 1
  const pct = Math.max(0, Math.min(100, (value / safeMax) * 100))
  return (
    <div
      className={clsx('ks-progress', `ks-progress--${tone}`)}
      role="progressbar"
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={max}
      aria-valuenow={Math.round(value)}
      aria-valuetext={valueText}
      style={{ height }}
    >
      <span className="ks-progress__fill" style={{ width: `${pct}%` }} />
    </div>
  )
}

/** Русская подпись значения перечисления; неизвестный код не показывается (UX-8). */
export function EnumBadge({
  dictionary,
  code,
  fallback = '—',
  title,
}: {
  dictionary: Record<string, { label: string; tone: string }>
  code: string | null | undefined
  fallback?: string
  title?: string
}) {
  if (!code) return <span className="ks-xs">{fallback}</span>
  const item = dictionary[code]
  if (!item) return <span className="ks-xs">{fallback}</span>
  return (
    <Badge tone={item.tone as BadgeTone} title={title}>
      {item.label}
    </Badge>
  )
}

export function Banner({
  tone = 'neutral',
  title,
  children,
  action,
}: {
  tone?: 'neutral' | 'warn' | 'brand' | 'danger' | 'ai'
  title?: ReactNode
  children?: ReactNode
  action?: ReactNode
}) {
  return (
    <div className={clsx('ks-banner', tone !== 'neutral' && `ks-banner--${tone}`)} role={tone === 'danger' ? 'alert' : undefined}>
      <div className="ks-col" style={{ gap: 4, flex: 1, minWidth: 0 }}>
        {title ? <strong>{title}</strong> : null}
        {children ? <span className="ks-sm">{children}</span> : null}
      </div>
      {action}
    </div>
  )
}

/** Пагинация списков: страница и размер живут в URL у вызывающего экрана. */
export function Pagination({
  page,
  size,
  total,
  onPageChange,
  onSizeChange,
  sizeOptions = [25, 50, 100],
}: {
  page: number
  size: number
  total: number
  onPageChange: (page: number) => void
  onSizeChange?: (size: number) => void
  sizeOptions?: number[]
}) {
  const pageCount = Math.max(1, Math.ceil(total / size))
  return (
    <div className="ks-pagination">
      <span className="ks-xs">
        Показано {total === 0 ? 0 : page * size + 1}–{Math.min((page + 1) * size, total)} из {total}
      </span>
      <div className="ks-row" style={{ gap: 8 }}>
        {onSizeChange ? (
          <label className="ks-xs" style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            На странице
            <select
              className="ks-select"
              style={{ width: 74, minHeight: 30 }}
              value={size}
              aria-label="Размер страницы"
              onChange={(event) => onSizeChange(Number(event.target.value))}
            >
              {sizeOptions.map((value) => (
                <option key={value} value={value}>
                  {value}
                </option>
              ))}
            </select>
          </label>
        ) : null}
        <Button variant="outline" size="sm" disabled={page === 0} onClick={() => onPageChange(page - 1)}>
          Назад
        </Button>
        <span className="ks-xs ks-nums">
          {page + 1} / {pageCount}
        </span>
        <Button
          variant="outline"
          size="sm"
          disabled={page + 1 >= pageCount}
          onClick={() => onPageChange(page + 1)}
        >
          Вперёд
        </Button>
      </div>
    </div>
  )
}

/* --------------------------- Small utilities ---------------------------- */

export function useDebounced<T>(value: T, delay = 300): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(value), delay)
    return () => window.clearTimeout(timer)
  }, [value, delay])
  return debounced
}

export function Id({ prefix }: { prefix: string }) {
  return <span id={useId()}>{prefix}</span>
}
