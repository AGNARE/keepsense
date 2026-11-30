import { ApiError } from '@/api/client'

/** Текст ошибки — из Problem JSON (ТЗ 10.2, п. 9). Никаких технических кодов в интерфейсе. */
export function errorText(error: unknown): string {
  if (error instanceof ApiError) return error.message
  if (error instanceof Error) return error.message
  return 'Не удалось выполнить запрос'
}

export function isConflict(error: unknown): boolean {
  return error instanceof ApiError && (error.code === 'CONFLICT_VERSION' || error.status === 409)
}

export function isForbidden(error: unknown): boolean {
  return error instanceof ApiError && error.status === 403
}

export const CONFLICT_MESSAGE =
  'Данные изменились, пока вы работали. Обновите страницу — изменения останутся за тем, кто сохранил их первым.'

export const FORBIDDEN_MESSAGE = 'Недостаточно прав для этого действия. Обратитесь к HR, если доступ нужен для работы.'
