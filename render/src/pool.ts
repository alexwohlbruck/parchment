import { fork, type ChildProcess } from 'node:child_process'
import type { EncodedTile, FromWorker, RenderJob, ToWorker } from './messages.ts'

export type Priority = 'interactive' | 'background'

interface Pending extends RenderJob {
  id: number
  priority: Priority
  resolve: (tiles: EncodedTile[]) => void
  reject: (err: Error) => void
}

interface Worker {
  process: ChildProcess
  ready: boolean
  /** The variant its map has loaded, which it keeps for the next job when it can. */
  variant: string | null
  job: Pending | null
  timer?: NodeJS.Timeout
  /** Restart it once its job is done: the styles changed. */
  stale: boolean
}

export class QueueFullError extends Error {}

/**
 * One render process per CPU. A process is replaced when it dies or when the styles change, never otherwise.
 * Background jobs (packs) wait for the interactive queue to empty and always leave one worker free for it.
 */
export class RenderPool {
  private readonly workers: Worker[] = []
  private readonly queue: Pending[] = []
  private readonly background: Pending[] = []
  private nextId = 1
  private styles: Record<string, object> = {}
  private readonly script: string
  private readonly size: number
  private readonly queueMax: number
  private readonly timeoutMs: number
  rendered = 0
  failed = 0

  constructor(script: string, size: number, queueMax: number, timeoutMs: number) {
    this.script = script
    this.size = size
    this.queueMax = queueMax
    this.timeoutMs = timeoutMs
  }

  get stats() {
    return {
      workers: this.workers.length,
      ready: this.workers.filter((w) => w.ready).length,
      busy: this.workers.filter((w) => w.job).length,
      queued: this.queue.length,
      background: this.background.length,
      rendered: this.rendered,
      failed: this.failed,
    }
  }

  setStyles(styles: Record<string, object>) {
    this.styles = styles
    if (!this.workers.length) {
      for (let i = 0; i < this.size; i++) this.workers.push(this.spawn())
      return
    }
    for (const worker of this.workers) {
      worker.stale = true
      if (!worker.job) this.replace(worker)
    }
  }

  render(job: RenderJob, priority: Priority = 'interactive'): Promise<EncodedTile[]> {
    const queue = priority === 'interactive' ? this.queue : this.background
    if (queue.length >= this.queueMax) return Promise.reject(new QueueFullError('render queue full'))
    return new Promise((resolve, reject) => {
      queue.push({ ...job, id: this.nextId++, priority, resolve, reject })
      this.dispatch()
    })
  }

  close() {
    for (const worker of this.workers) worker.process.kill()
  }

  private spawn(): Worker {
    const child = fork(this.script, { serialization: 'advanced', stdio: 'inherit' })
    const worker: Worker = { process: child, ready: false, variant: null, job: null, stale: false }
    child.send({ type: 'styles', styles: this.styles } satisfies ToWorker)
    child.on('message', (message: FromWorker) => this.onMessage(worker, message))
    child.on('exit', (code, signal) => this.onExit(worker, code, signal))
    return worker
  }

  private replace(worker: Worker) {
    worker.process.removeAllListeners('exit')
    worker.process.kill()
    const index = this.workers.indexOf(worker)
    if (index >= 0) this.workers[index] = this.spawn()
  }

  private onMessage(worker: Worker, message: FromWorker) {
    if (message.type === 'ready') {
      worker.ready = true
      this.dispatch()
      return
    }
    const job = worker.job
    if (!job || job.id !== message.id) return
    clearTimeout(worker.timer)
    worker.job = null
    if (message.type === 'done') {
      this.rendered++
      job.resolve(message.tiles.map((t) => ({ ...t, data: Buffer.from(t.data) })))
    } else {
      this.failed++
      job.reject(new Error(message.message))
    }
    if (worker.stale) this.replace(worker)
    this.dispatch()
  }

  private onExit(worker: Worker, code: number | null, signal: string | null) {
    console.error(`render worker ${worker.process.pid} exited (${code ?? signal}); restarting`)
    clearTimeout(worker.timer)
    worker.ready = false
    if (worker.job) {
      this.failed++
      worker.job.reject(new Error('render worker exited'))
      worker.job = null
    }
    const index = this.workers.indexOf(worker)
    if (index >= 0) setTimeout(() => {
      this.workers[index] = this.spawn()
    }, 1000)
  }

  private next(): Pending | undefined {
    if (this.queue.length) return this.queue.shift()
    const backgroundBusy = this.workers.filter((w) => w.job?.priority === 'background').length
    if (this.background.length && backgroundBusy < Math.max(1, this.workers.length - 1)) return this.background.shift()
    return undefined
  }

  private dispatch() {
    while (this.queue.length || this.background.length) {
      const idle = this.workers.filter((w) => w.ready && !w.job && !w.stale)
      if (!idle.length) return
      const job = this.next()
      if (!job) return
      const worker = idle.find((w) => w.variant === job.variant) ?? idle[0]
      worker.job = job
      worker.variant = job.variant
      worker.timer = setTimeout(() => worker.process.kill('SIGKILL'), this.timeoutMs)
      const { resolve: _resolve, reject: _reject, priority: _priority, ...message } = job
      worker.process.send({ type: 'render', ...message } satisfies ToWorker)
    }
  }
}
