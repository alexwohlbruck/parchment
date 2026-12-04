import { describe, expect, it } from 'vitest'
import { frameIntervalFor, MAX_MOVING_FRAME_MS, MIN_CRUISE_FRAME_MS, MIN_FRAME_MS, MIN_PAN_FRAME_MS, STILL_FRAME_MS, type CameraMotion } from './frame-pacing'

const motion = (over: Partial<CameraMotion>): CameraMotion => ({
  speed: 0,
  zoom: 17,
  lat: 35,
  pitch: 0,
  zoomVelocity: 0,
  bearingVelocity: 0,
  pitchVelocity: 0,
  ...over,
})

describe('frameIntervalFor', () => {
  it('draws about once a second at a standstill', () => {
    expect(frameIntervalFor(motion({}), 1)).toBe(STILL_FRAME_MS)
  })

  it('draws a walk far less often than a drive', () => {
    const walk = frameIntervalFor(motion({ speed: 1.4, zoom: 18 }), 1)
    const drive = frameIntervalFor(motion({ speed: 13, zoom: 17 }), 1)
    expect(walk).toBeGreaterThan(drive * 2)
    expect(walk).toBeLessThanOrEqual(MAX_MOVING_FRAME_MS)
  })

  it('draws every frame while the camera swings round', () => {
    expect(frameIntervalFor(motion({ speed: 13, bearingVelocity: 90 }), 1)).toBe(MIN_FRAME_MS)
  })

  it('slides straight on at no more than 30 fps', () => {
    expect(frameIntervalFor(motion({ speed: 30, zoom: 18 }), 1)).toBe(MIN_PAN_FRAME_MS)
  })

  it('spaces frames further for a coarser step', () => {
    const m = motion({ speed: 8, zoom: 16 })
    expect(frameIntervalFor(m, 2)).toBeCloseTo(frameIntervalFor(m, 1) * 2)
  })

  it('steps twice as far on a straight run between turns, at no more than 10 fps', () => {
    const drive = motion({ speed: 13, zoom: 17 })
    expect(frameIntervalFor(drive, 1.5, true)).toBeCloseTo(frameIntervalFor(drive, 1.5) * 2)
    expect(frameIntervalFor(motion({ speed: 30, zoom: 18 }), 1.5, true)).toBe(MIN_CRUISE_FRAME_MS)
  })

  it('keeps full pace while the camera is still settling, cruising or not', () => {
    const m = motion({ speed: 13, zoom: 17, bearingVelocity: 2 })
    expect(frameIntervalFor(m, 1.5, true)).toBe(frameIntervalFor(m, 1.5))
  })
})
