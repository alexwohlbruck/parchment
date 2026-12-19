import { logger } from '../../lib/logger'

/** Backstop for work written by something other than this process, such as another instance or a manual edit. */
const MAX_SLEEP_MS = 6 * 60 * 60_000
const RETRY_MS = 5 * 60_000

export interface DueSweepOptions {
  name: string
  /** Does whatever is due, then returns when the next item falls due, or null if nothing is pending. */
  run: (now: Date) => Promise<Date | null>
  maxSleepMs?: number
}

export interface DueSweep {
  start(): void
  /** Wake the sweep by `at`, when new work is created. */
  dueBy(at: Date | number): void
  stop(): void
}

/**
 * A sweep that sleeps until its next item is due instead of polling. An idle
 * server makes no queries, so a serverless database can suspend.
 */
export function dueSweep({ name, run, maxSleepMs = MAX_SLEEP_MS }: DueSweepOptions): DueSweep {
  let started = false
  let running = false
  let timer: ReturnType<typeof setTimeout> | undefined
  let wakeAt = Infinity
  let pendingAt = Infinity

  const schedule = (at: number) => {
    const target = Math.min(at, Date.now() + maxSleepMs)
    if (timer && target >= wakeAt) return
    clearTimeout(timer)
    wakeAt = target
    timer = setTimeout(tick, Math.max(0, target - Date.now()))
    timer.unref?.()
  }

  const tick = async () => {
    timer = undefined
    wakeAt = Infinity
    running = true
    let next: number
    try {
      const due = await run(new Date())
      next = due ? due.getTime() : Infinity
    } catch (err) {
      logger.error({ err }, `${name} failed`)
      next = Date.now() + RETRY_MS
    } finally {
      running = false
    }
    schedule(Math.min(next, pendingAt))
    pendingAt = Infinity
  }

  return {
    start() {
      if (started) return
      started = true
      schedule(Date.now())
    },
    dueBy(at) {
      if (!started) return
      const time = typeof at === 'number' ? at : at.getTime()
      if (running) pendingAt = Math.min(pendingAt, time)
      else schedule(time)
    },
    stop() {
      clearTimeout(timer)
      timer = undefined
      wakeAt = Infinity
      started = false
    },
  }
}

/** The earliest of `times`, ignoring nulls. */
export function earliest(...times: (Date | null | undefined)[]): Date | null {
  let min: Date | null = null
  for (const t of times) if (t && (!min || t < min)) min = t
  return min
}
