import { mkdir, readFile, readdir, rename, stat, unlink, writeFile } from 'node:fs/promises'
import { dirname, join, relative } from 'node:path'

/** Encoded tiles on disk, least recently used evicted first once over `maxBytes`. Pinned tiles are never evicted. */
export class DiskCache {
  private readonly entries = new Map<string, number>()
  private readonly pins = new Map<string, number>()
  private bytes = 0
  private evicting = false
  private readonly dir: string
  private readonly maxBytes: number

  constructor(dir: string, maxBytes: number) {
    this.dir = dir
    this.maxBytes = maxBytes
  }

  get stats() {
    return { files: this.entries.size, bytes: this.bytes, maxBytes: this.maxBytes, pinned: this.pins.size }
  }

  /** Keeps `key` through eviction until it is unpinned as many times; it needn't exist yet. */
  pin(key: string) {
    this.pins.set(key, (this.pins.get(key) ?? 0) + 1)
  }

  unpin(key: string) {
    const left = (this.pins.get(key) ?? 1) - 1
    if (left > 0) this.pins.set(key, left)
    else this.pins.delete(key)
  }

  has(key: string): boolean {
    return this.entries.has(key)
  }

  sizeOf(key: string): number | undefined {
    return this.entries.get(key)
  }

  /** Indexes what an earlier run left, oldest first, so it is evicted first. */
  async load(): Promise<void> {
    await mkdir(this.dir, { recursive: true })
    const found: { key: string; size: number; mtime: number }[] = []
    const walk = async (path: string): Promise<void> => {
      for (const entry of await readdir(path, { withFileTypes: true })) {
        const full = join(path, entry.name)
        if (entry.isDirectory()) {
          if (!entry.name.startsWith('.')) await walk(full)
        }
        else if (!entry.name.endsWith('.tmp')) {
          const info = await stat(full)
          found.push({ key: relative(this.dir, full), size: info.size, mtime: info.mtimeMs })
        }
      }
    }
    await walk(this.dir)
    found.sort((a, b) => a.mtime - b.mtime)
    for (const { key, size } of found) if (!this.entries.has(key)) this.track(key, size)
    await this.evict()
  }

  async get(key: string): Promise<Buffer | null> {
    const size = this.entries.get(key)
    if (size === undefined) return null
    try {
      const data = await readFile(join(this.dir, key))
      this.entries.delete(key)
      this.entries.set(key, size)
      return data
    } catch {
      this.forget(key)
      return null
    }
  }

  async put(key: string, data: Uint8Array): Promise<void> {
    const path = join(this.dir, key)
    const tmp = `${path}.${process.pid}.${Math.random().toString(36).slice(2)}.tmp`
    await mkdir(dirname(path), { recursive: true })
    await writeFile(tmp, data)
    await rename(tmp, path)
    this.forget(key)
    this.track(key, data.byteLength)
    await this.evict()
  }

  private track(key: string, size: number) {
    this.entries.set(key, size)
    this.bytes += size
  }

  private forget(key: string) {
    const size = this.entries.get(key)
    if (size === undefined) return
    this.entries.delete(key)
    this.bytes -= size
  }

  private async evict() {
    if (this.evicting || this.bytes <= this.maxBytes) return
    this.evicting = true
    try {
      const target = this.maxBytes * 0.9
      for (const key of [...this.entries.keys()]) {
        if (this.bytes <= target) break
        if (this.pins.has(key)) continue
        this.forget(key)
        await unlink(join(this.dir, key)).catch(() => {})
      }
    } finally {
      this.evicting = false
    }
  }
}
