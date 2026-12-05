import { describe, expect, it } from 'vitest'
import { mayNotRun, type TrackedRun } from './run-tracking'

const run = (ms: number, realTime: boolean, extra: Partial<TrackedRun> = {}): TrackedRun => ({ ms, realTime, ...extra })

describe('mayNotRun', () => {
  it('flags an untracked run when a later one is tracked', () => {
    const ghost = run(1, false)
    expect(mayNotRun(ghost, [ghost, run(2, true)])).toBe(true)
  })

  it('trusts an untracked run when nothing later is tracked yet', () => {
    const next = run(2, false)
    expect(mayNotRun(next, [run(1, true), next, run(3, false)])).toBe(false)
  })

  it('never flags a tracked or cancelled run', () => {
    const runs = [run(1, true), run(2, false, { cancelled: true }), run(3, true)]
    expect(mayNotRun(runs[0], runs)).toBe(false)
    expect(mayNotRun(runs[1], runs)).toBe(false)
  })

  it('ignores a later tracked run that is cancelled', () => {
    const ghost = run(1, false)
    expect(mayNotRun(ghost, [ghost, run(2, true, { cancelled: true })])).toBe(false)
  })

  it('only compares runs of the same line on a merged board', () => {
    const four = run(1, false, { route: { shortName: '4' } })
    expect(mayNotRun(four, [four, run(2, true, { route: { shortName: '5' } })])).toBe(false)
    expect(mayNotRun(four, [four, run(3, true, { route: { shortName: '4' } })])).toBe(true)
  })
})
