/** In-memory fixed-window counters, keyed by any string. */
interface Bucket {
  count: number
  resetAt: number
}

export class RateLimiter {
  private buckets = new Map<string, Bucket>()
  private nextSweep = 0

  constructor(
    readonly limit: number,
    readonly windowMs: number,
  ) {}

  /** Seconds until the key may retry, or 0 when the hit is allowed. */
  hit(key: string, now = Date.now()): number {
    this.sweep(now)
    const bucket = this.buckets.get(key)
    if (!bucket || bucket.resetAt <= now) {
      this.buckets.set(key, { count: 1, resetAt: now + this.windowMs })
      return 0
    }
    bucket.count += 1
    if (bucket.count <= this.limit) return 0
    return Math.max(1, Math.ceil((bucket.resetAt - now) / 1000))
  }

  get size() {
    return this.buckets.size
  }

  private sweep(now: number) {
    if (now < this.nextSweep) return
    this.nextSweep = now + this.windowMs
    for (const [key, bucket] of this.buckets) {
      if (bucket.resetAt <= now) this.buckets.delete(key)
    }
  }
}
