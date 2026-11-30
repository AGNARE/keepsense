import type { ProblemDetail } from './types'

/**
 * HTTP-клиент: cookie-сессия, CSRF (double-submit, решение 16.4), Problem JSON (раздел 6.6).
 * Любая ошибка приводится к ApiError с кодом из ответа сервера — интерфейс показывает текст по коду.
 */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly detail?: string
  readonly fields?: { field: string; message: string }[]
  readonly requestId?: string

  constructor(status: number, problem: ProblemDetail | null) {
    super(problem?.detail ?? defaultMessage(status))
    this.name = 'ApiError'
    this.status = status
    this.code = problem?.code ?? codeFromStatus(status)
    this.detail = problem?.detail
    this.fields = problem?.errors?.map((error) => ({ field: error.field, message: error.message }))
    this.requestId = problem?.requestId
  }
}

function codeFromStatus(status: number): string {
  if (status === 401) return 'UNAUTHENTICATED'
  if (status === 403) return 'ACCESS_DENIED'
  if (status === 404) return 'NOT_FOUND'
  if (status === 409) return 'CONFLICT_VERSION'
  if (status === 422 || status === 400) return 'VALIDATION_FAILED'
  if (status === 429) return 'RATE_LIMITED'
  return 'INTERNAL_ERROR'
}

function defaultMessage(status: number): string {
  if (status === 401) return 'Требуется вход в систему'
  if (status === 403) return 'Недостаточно прав для этого действия'
  if (status === 404) return 'Не найдено'
  if (status === 409) return 'Данные уже изменились, обновите страницу'
  if (status === 429) return 'Слишком много запросов, попробуйте через минуту'
  if (status >= 500) return 'Сервис временно недоступен, попробуйте позже'
  return 'Запрос не выполнен'
}

const BASE = '/api/v1'

let csrfToken: string | null = null

function readCookie(name: string): string | null {
  const match = document.cookie.match(new RegExp(`(?:^|; )${name}=([^;]*)`))
  return match ? decodeURIComponent(match[1]) : null
}

export async function ensureCsrf(): Promise<string | null> {
  if (csrfToken) return csrfToken
  try {
    const response = await fetch(`${BASE}/csrf`, { credentials: 'include' })
    if (response.ok) {
      const body = (await response.json()) as { token?: string }
      csrfToken = body.token ?? readCookie('XSRF-TOKEN')
    } else {
      csrfToken = readCookie('XSRF-TOKEN')
    }
  } catch {
    csrfToken = readCookie('XSRF-TOKEN')
  }
  return csrfToken
}

export function resetCsrf(): void {
  csrfToken = null
}

interface RequestOptions {
  method?: string
  body?: unknown
  signal?: AbortSignal
  raw?: boolean
  /** Дополнительные заголовки: `Idempotency-Key` для создания действий (FR-ACT-5). */
  headers?: Record<string, string>
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const method = options.method ?? 'GET'
  const headers: Record<string, string> = { Accept: 'application/json', ...options.headers }
  const needsCsrf = method !== 'GET' && method !== 'HEAD'
  if (needsCsrf) {
    const token = await ensureCsrf()
    if (token) headers['X-XSRF-TOKEN'] = token
  }
  if (options.body !== undefined && !(options.body instanceof FormData)) {
    headers['Content-Type'] = 'application/json'
  }

  const response = await fetch(`${BASE}${path}`, {
    method,
    headers,
    credentials: 'include',
    signal: options.signal,
    body:
      options.body === undefined
        ? undefined
        : options.body instanceof FormData
          ? options.body
          : JSON.stringify(options.body),
  })

  if (response.status === 401) {
    resetCsrf()
  }

  if (!response.ok) {
    let problem: ProblemDetail | null = null
    try {
      problem = (await response.json()) as ProblemDetail
    } catch {
      problem = null
    }
    throw new ApiError(response.status, problem)
  }

  if (response.status === 204 || options.raw) {
    // raw используется для CSV/файлов, которые читаются отдельно
    return undefined as T
  }

  const text = await response.text()
  if (!text) return undefined as T
  return JSON.parse(text) as T
}

export async function downloadFile(path: string, filename: string): Promise<void> {
  const response = await fetch(`${BASE}${path}`, { credentials: 'include' })
  if (!response.ok) throw new ApiError(response.status, null)
  const blob = await response.blob()
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  URL.revokeObjectURL(url)
}

export async function uploadFile<T>(path: string, file: File, extra?: Record<string, string>): Promise<T> {
  const token = await ensureCsrf()
  const form = new FormData()
  form.append('file', file)
  Object.entries(extra ?? {}).forEach(([key, value]) => form.append(key, value))
  const response = await fetch(`${BASE}${path}`, {
    method: 'POST',
    credentials: 'include',
    headers: token ? { 'X-XSRF-TOKEN': token } : undefined,
    body: form,
  })
  if (!response.ok) {
    let problem: ProblemDetail | null = null
    try {
      problem = (await response.json()) as ProblemDetail
    } catch {
      problem = null
    }
    throw new ApiError(response.status, problem)
  }
  return (await response.json()) as T
}
