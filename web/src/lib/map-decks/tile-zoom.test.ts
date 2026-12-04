import { expect, test } from 'vitest'
import { tileZoomAt, tileZoomFrame } from './tile-zoom'

const view = (pitch: number) => ({ zoom: 19, fovInRadians: (36.87 * Math.PI) / 180, pitchInRadians: (pitch * Math.PI) / 180, cameraToCenterDistance: 700, worldSize: 512 * 2 ** 19 })

test('the centre of a flat view loads at its own zoom', () => {
  const frame = tileZoomFrame(view(0))
  expect(tileZoomAt(frame, 0, frame[3])).toBeCloseTo(19 - Math.log2(Math.cos((18.435 * Math.PI) / 180)), 2)
})

test('a pitched view loads lower zooms the farther a point is from the camera', () => {
  const frame = tileZoomFrame(view(75))
  const at = (across: number) => tileZoomAt(frame, across, frame[3])
  expect(at(frame[1] * 0.2)).toBeGreaterThan(at(frame[1]))
  expect(at(frame[1] * 4)).toBeLessThan(at(frame[1]) - 2)
})
