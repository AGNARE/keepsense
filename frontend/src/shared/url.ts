import { useCallback } from 'react'
import { useSearchParams } from 'react-router-dom'

/**
 * Состояние страницы живёт в URL (ТЗ 10.2, UX-4): фильтры, вкладки, выбранная сущность.
 * Хук даёт единый способ менять параметры, не теряя остальные.
 */
export function useUrlState() {
  const [params, setParams] = useSearchParams()

  const update = useCallback(
    (
      updates: Record<string, string | number | string[] | null | undefined>,
      options: { replace?: boolean; resetPage?: boolean } = {},
    ) => {
      const next = new URLSearchParams(params)
      Object.entries(updates).forEach(([key, value]) => {
        if (value === null || value === undefined || value === '' || (Array.isArray(value) && value.length === 0)) {
          next.delete(key)
          return
        }
        if (Array.isArray(value)) {
          next.delete(key)
          value.forEach((item) => next.append(key, item))
          return
        }
        next.set(key, String(value))
      })
      if (options.resetPage) next.delete('page')
      setParams(next, { replace: options.replace ?? true })
    },
    [params, setParams],
  )

  const reset = useCallback(() => setParams(new URLSearchParams(), { replace: true }), [setParams])

  return { params, update, reset }
}

/** Числовой параметр с безопасным значением по умолчанию. */
export function intParam(params: URLSearchParams, key: string, fallback: number): number {
  const raw = params.get(key)
  if (!raw) return fallback
  const parsed = Number.parseInt(raw, 10)
  return Number.isFinite(parsed) && parsed >= 0 ? parsed : fallback
}

/** Строковый параметр, ограниченный известным набором значений. */
export function enumParam<T extends string>(
  params: URLSearchParams,
  key: string,
  allowed: readonly T[],
  fallback: T,
): T
export function enumParam<T extends string>(params: URLSearchParams, key: string, allowed: readonly T[]): T | ''
export function enumParam<T extends string>(
  params: URLSearchParams,
  key: string,
  allowed: readonly T[],
  fallback: T | '' = '',
): T | '' {
  const raw = params.get(key)
  return raw && (allowed as readonly string[]).includes(raw) ? (raw as T) : fallback
}
