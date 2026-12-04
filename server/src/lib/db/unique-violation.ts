const UNIQUE_VIOLATION = '23505'

// postgres.js puts the SQLSTATE on `.code`; drizzle may wrap the error and leave it on `.cause`.
export function isUniqueViolation(err: unknown): boolean {
  const e = err as { code?: string; cause?: { code?: string } } | null
  return e?.code === UNIQUE_VIOLATION || e?.cause?.code === UNIQUE_VIOLATION
}
