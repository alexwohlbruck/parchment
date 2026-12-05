export interface TrackedRun {
  ms: number
  realTime: boolean
  cancelled?: boolean
  route?: { shortName?: string }
}

/**
 * A run with no vehicle while a later run of the same line already has one.
 * Agencies rarely cancel a run they can't staff; they just never track it.
 */
export function mayNotRun(run: TrackedRun, runs: readonly TrackedRun[]): boolean {
  if (run.realTime || run.cancelled) return false
  const line = run.route?.shortName
  return runs.some(
    (other) =>
      other.ms > run.ms &&
      other.realTime &&
      !other.cancelled &&
      (line == null || other.route?.shortName == null || other.route.shortName === line),
  )
}
