import { apiError } from '../../lib/api/api-error'
export function notFound(set: { status?: unknown }, error: string) {
  set.status = 404
  return apiError(error)
}
