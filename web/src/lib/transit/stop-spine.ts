/**
 * Where a point `d` along the route falls on a column of stops, given each
 * stop's pixel centre and distance along the route. Placed between the two
 * stops it is actually between; a point off the drawn path pins to the end it
 * is nearest. The stops may run in either direction.
 */
export function interpolateAlongStops(
  centers: number[],
  along: number[],
  distance: number,
): number {
  const d = Math.min(Math.max(distance, Math.min(...along)), Math.max(...along))
  for (let i = 0; i < along.length - 1; i++) {
    const lo = Math.min(along[i], along[i + 1])
    const hi = Math.max(along[i], along[i + 1])
    if (d < lo || d > hi) continue
    const t = hi === lo ? 0 : (d - lo) / (hi - lo)
    return centers[i] + (centers[i + 1] - centers[i]) * (along[i] <= along[i + 1] ? t : 1 - t)
  }
  return centers[centers.length - 1]
}

/**
 * Where a run is by its timetable, as a pixel offset between the last call it
 * has made and the next. `times` holds each stop's call in ms, null where the
 * run has none. Null once the run has finished, or when it has no times.
 */
export function timetablePosition(
  centers: number[],
  times: Array<number | null>,
  now: number,
): number | null {
  const timed = times
    .map((ms, i) => ({ i, ms }))
    .filter((x): x is { i: number; ms: number } => x.ms !== null)
  if (!timed.length || now >= timed[timed.length - 1].ms) return null
  const next = timed.findIndex(x => x.ms > now)
  if (next <= 0) return centers[timed[0].i]
  const a = timed[next - 1]
  const b = timed[next]
  const t = (now - a.ms) / (b.ms - a.ms)
  return centers[a.i] + (centers[b.i] - centers[a.i]) * t
}
