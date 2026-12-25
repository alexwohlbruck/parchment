const ISO = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:?\d{2})$/

/** Moves every ISO timestamp in a recorded response by `ms`, keeping each one's own offset notation. */
export function shiftTimes<T>(value: T, ms: number): T {
  if (typeof value === 'string' && ISO.test(value)) {
    const shifted = new Date(Date.parse(value) + ms)
    return (value.endsWith('Z') ? shifted.toISOString() : withOffset(shifted, value)) as T
  }
  if (Array.isArray(value)) return value.map((item) => shiftTimes(item, ms)) as T
  if (value && typeof value === 'object') {
    return Object.fromEntries(Object.entries(value).map(([key, item]) => [key, shiftTimes(item, ms)])) as T
  }
  return value
}

function withOffset(date: Date, original: string): string {
  const offset = /([+-])(\d{2}):?(\d{2})$/.exec(original)!
  const minutes = (offset[1] === '-' ? -1 : 1) * (Number(offset[2]) * 60 + Number(offset[3]))
  const local = new Date(date.getTime() + minutes * 60_000).toISOString().slice(0, 19)
  return `${local}${offset[1]}${offset[2]}:${offset[3]}`
}

export const minutesAgo = (minutes: number) => new Date(Date.now() - minutes * 60_000).toISOString()
export const daysAgo = (days: number) => minutesAgo(days * 1440)
