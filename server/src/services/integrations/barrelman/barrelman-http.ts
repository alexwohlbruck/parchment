import axios, { type AxiosError, type InternalAxiosRequestConfig } from 'axios'
import { TransitGate } from '../../../lib/transit/request-gate'

/**
 * All Barrelman HTTP traffic flows through one bounded connection pool.
 *
 * A single intermodal trip plan fans out hard: up to seven intermodal queries
 * of up to 10 itineraries each (and barrelman fans a walk search out to up to
 * 16 station-pair MOTIS queries of its own), each itinerary re-routing 2-3
 * walk legs through GraphHopper — 100+ concurrent requests for one user
 * action, none of it capped. Under
 * that load Barrelman's event loop saturates, MOTIS queries cross their 30s
 * timeout, and GraphHopper keep-alive sockets get reset ("socket connection
 * closed unexpectedly"). Every later request blocks behind it and the app
 * stops responding until the process is restarted.
 *
 * The semaphore caps in-flight requests so the fan-out queues instead of
 * stampeding. Slots are held only for the HTTP round-trip — acquired in the
 * request interceptor, released in the response interceptor on both success
 * and failure — never across orchestration, so there is no nesting/deadlock.
 * Tune the cap to Barrelman's headroom: high enough that one trip plan isn't
 * serialized, low enough that concurrent plans can't stampede the process.
 */
const BARRELMAN_MAX_CONCURRENCY = 48

export class Semaphore {
  private active = 0
  private readonly waiters: Array<() => void> = []

  constructor(private readonly max: number) {}

  async acquire(): Promise<void> {
    if (this.active < this.max) {
      this.active++
      return
    }
    await new Promise<void>((resolve) => this.waiters.push(resolve))
  }

  release(): void {
    const next = this.waiters.shift()
    if (next) {
      next() // hand the slot straight to the next waiter; active is unchanged
    } else {
      this.active--
    }
  }
}

/**
 * Interactive reads (search, autocomplete, place detail) run on their OWN pool,
 * separate from the routing/transit fan-out above. These are latency-critical —
 * fired while the user types — and individually cheap (~20ms). They must never
 * queue behind a trip plan's 100+ slow MOTIS/walk-leg requests: sharing one
 * limiter meant a single directions lookup saturated all slots for up to 25s,
 * so concurrent autocomplete requests blew past their 5s timeout and silently
 * returned no results. A dedicated pool keeps search responsive under that load
 * while still capping interactive concurrency so it can't stampede Barrelman.
 */
const BARRELMAN_INTERACTIVE_CONCURRENCY = 24

/** Covers the few seconds Barrelman is unreachable while a deploy restarts it. */
export const RESTART_RETRY_DELAYS_MS = [500, 1000, 2000, 3000]
const RESTART_STATUSES = new Set([502, 503])
const RESTART_CODES = new Set(['ECONNREFUSED', 'ECONNRESET', 'EAI_AGAIN', 'ConnectionRefused', 'ConnectionClosed'])

type RetryConfig = InternalAxiosRequestConfig & { restartAttempt?: number }

export function isRestartError(error: AxiosError): boolean {
  const status = error.response?.status
  if (status) return RESTART_STATUSES.has(status)
  return RESTART_CODES.has(error.code ?? '')
}

const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))

/**
 * Build an axios instance whose in-flight requests are bounded by `limiter`.
 * Slots are held only for the HTTP round-trip — acquired in the request
 * interceptor, released in the response interceptor on both success and failure.
 */
export function createLimitedHttp(limiter: Semaphore, retryDelaysMs = RESTART_RETRY_DELAYS_MS) {
  const http = axios.create()
  http.interceptors.request.use(async (config) => {
    await limiter.acquire()
    return config
  })
  http.interceptors.response.use(
    (response) => {
      limiter.release()
      return response
    },
    async (error: AxiosError) => {
      limiter.release()
      const config = error.config as RetryConfig | undefined
      const attempt = config?.restartAttempt ?? 0
      if (!config || axios.isCancel(error) || attempt >= retryDelaysMs.length || !isRestartError(error)) {
        throw error
      }
      await sleep(retryDelaysMs[attempt])
      if (config.signal?.aborted) throw error
      config.restartAttempt = attempt + 1
      return http.request(config)
    },
  )
  return http
}

/**
 * Shared axios instance for routing/transit Barrelman calls. Use this — never
 * the bare `axios` import — for those requests, or the concurrency cap is bypassed.
 */
export const barrelmanHttp = createLimitedHttp(new Semaphore(BARRELMAN_MAX_CONCURRENCY))

/**
 * Dedicated axios instance for interactive search/autocomplete/place reads so
 * they can't be starved by the routing fan-out on `barrelmanHttp`.
 */
export const barrelmanSearchHttp = createLimitedHttp(
  new Semaphore(BARRELMAN_INTERACTIVE_CONCURRENCY),
  [300, 700],
)

/**
 * Barrelman's per-account cap on simultaneous `/transit` requests. Every
 * transit call queues here and a 429 is retried, so a plan's fan-out degrades
 * to waiting rather than to silently missing itineraries.
 */
export const transitGate = new TransitGate({
  concurrency: Number(process.env.BARRELMAN_TRANSIT_CONCURRENCY ?? 4),
  maxRetries: 3,
  maxRetryWaitMs: 3000,
})
