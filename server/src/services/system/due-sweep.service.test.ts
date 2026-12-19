import { afterEach, describe, expect, it } from 'bun:test'
import { dueSweep, earliest, type DueSweep } from './due-sweep.service'

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))

let sweep: DueSweep | undefined
afterEach(() => sweep?.stop())

describe('dueSweep', () => {
  it('runs once at start and sleeps when nothing is pending', async () => {
    let runs = 0
    sweep = dueSweep({ name: 'test', run: async () => (runs++, null) })
    sweep.start()
    await wait(30)
    expect(runs).toBe(1)
  })

  it('wakes when the next item falls due', async () => {
    let runs = 0
    sweep = dueSweep({
      name: 'test',
      run: async () => (++runs === 1 ? new Date(Date.now() + 20) : null),
    })
    sweep.start()
    await wait(60)
    expect(runs).toBe(2)
  })

  it('wakes early for new work', async () => {
    let runs = 0
    sweep = dueSweep({ name: 'test', run: async () => (runs++, null) })
    sweep.start()
    await wait(10)
    sweep.dueBy(Date.now() + 10)
    await wait(40)
    expect(runs).toBe(2)
  })

  it('keeps work announced during a run', async () => {
    let runs = 0
    sweep = dueSweep({
      name: 'test',
      run: async () => {
        runs++
        if (runs === 1) sweep!.dueBy(Date.now())
        await wait(5)
        return null
      },
    })
    sweep.start()
    await wait(50)
    expect(runs).toBe(2)
  })

  it('ignores work announced before start', async () => {
    let runs = 0
    sweep = dueSweep({ name: 'test', run: async () => (runs++, null) })
    sweep.dueBy(Date.now())
    await wait(20)
    expect(runs).toBe(0)
  })

  it('caps the sleep at maxSleepMs', async () => {
    let runs = 0
    sweep = dueSweep({ name: 'test', maxSleepMs: 15, run: async () => (runs++, null) })
    sweep.start()
    await wait(50)
    expect(runs).toBeGreaterThanOrEqual(3)
  })
})

describe('earliest', () => {
  it('skips nulls', () => {
    const a = new Date(1000)
    const b = new Date(500)
    expect(earliest(null, a, undefined, b)).toBe(b)
    expect(earliest(null)).toBeNull()
  })
})
