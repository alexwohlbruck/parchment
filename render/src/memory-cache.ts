/** A byte-bounded LRU of buffers. */
export class MemoryCache {
  private readonly entries = new Map<string, Buffer>()
  private bytes = 0
  private readonly maxBytes: number

  constructor(maxBytes: number) {
    this.maxBytes = maxBytes
  }

  get(key: string): Buffer | undefined {
    const hit = this.entries.get(key)
    if (hit) {
      this.entries.delete(key)
      this.entries.set(key, hit)
    }
    return hit
  }

  set(key: string, value: Buffer): void {
    const old = this.entries.get(key)
    if (old) {
      this.entries.delete(key)
      this.bytes -= old.length
    }
    if (value.length > this.maxBytes) return
    this.entries.set(key, value)
    this.bytes += value.length
    for (const [oldest, buf] of this.entries) {
      if (this.bytes <= this.maxBytes) break
      this.entries.delete(oldest)
      this.bytes -= buf.length
    }
  }
}
