import { describe, expect, it } from 'vitest'
import { isPressingTransitEvent, transitAnnouncement } from './transit-announcement'
import type { TransitStage } from './transit-progress'

const ride = {
  lineName: 'Q',
  headsign: '96 St',
  directionLabel: 'Uptown',
  boardingPosition: { section: 'front' as const, fraction: 0.9, savesSeconds: 40, toward: 'exit' as const, landmark: 'the Canal St & 6 Av · NE', platformWalkSeconds: 45 },
}

describe('transitAnnouncement', () => {
  it('names the boarding stop and where to stand while waiting with time to walk there', () => {
    const stage: TransitStage = { kind: 'wait', segmentIndex: 1, stop: 'Canal St', departureMs: 200_000 }
    expect(transitAnnouncement(stage, 'wait', ride, 0)).toEqual({
      kind: 'transit',
      event: 'wait',
      line: 'Q',
      headsign: '96 St',
      direction: 'Uptown',
      stop: 'Canal St',
      boarding: { section: 'front', target: { kind: 'exit', name: 'Canal St & 6 Av' }, waitSeconds: 200 },
    })
  })

  it('drops the walk time when the vehicle is too close', () => {
    const stage: TransitStage = { kind: 'wait', segmentIndex: 1, stop: 'Canal St', departureMs: 60_000 }
    expect(transitAnnouncement(stage, 'wait', ride, 0).boarding?.waitSeconds).toBeNull()
  })

  it('names the alighting stop once aboard, with no boarding cue', () => {
    const stage = { kind: 'riding', segmentIndex: 1, alight: '57 St' } as TransitStage
    const said = transitAnnouncement(stage, 'alight-next', ride, 0)
    expect(said.stop).toBe('57 St')
    expect(said.boarding).toBeUndefined()
  })

  it('names the missed stop', () => {
    expect(transitAnnouncement({ kind: 'missed-stop', segmentIndex: 1, alight: '57 St' }, 'missed-stop', ride, 0).stop).toBe('57 St')
  })

  it('leaves the line blank when the segment is gone', () => {
    const stage: TransitStage = { kind: 'missed-vehicle', segmentIndex: 1, stop: 'Canal St', departureMs: 0 }
    expect(transitAnnouncement(stage, 'missed-vehicle', undefined, 0)).toMatchObject({ line: '', stop: 'Canal St' })
  })
})

describe('isPressingTransitEvent', () => {
  it('is pressing to get off now or after missing something', () => {
    expect(isPressingTransitEvent('alight-now')).toBe(true)
    expect(isPressingTransitEvent('missed-vehicle')).toBe(true)
    expect(isPressingTransitEvent('missed-stop')).toBe(true)
  })

  it('is not pressing to wait or to get off at the next stop', () => {
    expect(isPressingTransitEvent('wait')).toBe(false)
    expect(isPressingTransitEvent('alight-next')).toBe(false)
  })
})
