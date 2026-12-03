export function notFound(set: { status?: unknown }, error: string) {
  set.status = 404
  return { error }
}
