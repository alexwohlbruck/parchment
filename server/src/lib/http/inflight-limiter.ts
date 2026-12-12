/** Caps how many requests per key run at once; `acquire` returns a release, or null when the key is at its cap. */
export class InflightLimiter {
  private readonly counts = new Map<string, number>()
  private readonly limit: number

  constructor(limit: number) {
    this.limit = limit
  }

  acquire(key: string): (() => void) | null {
    const count = this.counts.get(key) ?? 0
    if (count >= this.limit) return null
    this.counts.set(key, count + 1)
    let released = false
    return () => {
      if (released) return
      released = true
      const left = (this.counts.get(key) ?? 1) - 1
      if (left > 0) this.counts.set(key, left)
      else this.counts.delete(key)
    }
  }
}
