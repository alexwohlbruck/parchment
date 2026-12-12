import { describe, it } from 'node:test'
import assert from 'node:assert/strict'
import { cropOf, isTile, metatileOf, metatileTiles, renderView } from './tile-math.ts'

describe('isTile', () => {
  it('accepts tiles inside the zoom range and the world', () => {
    assert.ok(isTile({ z: 0, x: 0, y: 0 }))
    assert.ok(isTile({ z: 18, x: 2 ** 18 - 1, y: 0 }))
    assert.ok(!isTile({ z: 19, x: 0, y: 0 }))
    assert.ok(!isTile({ z: 3, x: 8, y: 0 }))
    assert.ok(!isTile({ z: 3, x: 1.5, y: 0 }))
  })
})

describe('metatileOf', () => {
  it('snaps to the square that holds the tile', () => {
    assert.deepEqual(metatileOf({ z: 15, x: 9651, y: 12318 }), { z: 15, x0: 9650, y0: 12318, size: 2 })
  })

  it('never exceeds the world', () => {
    assert.deepEqual(metatileOf({ z: 0, x: 0, y: 0 }), { z: 0, x0: 0, y0: 0, size: 1 })
    assert.equal(metatileTiles(metatileOf({ z: 1, x: 1, y: 1 })).length, 4)
  })
})

describe('renderView', () => {
  it('draws a metatile as one engine tile at zoom z − 1', () => {
    const view = renderView({ z: 1, x0: 0, y0: 0, size: 2 })
    assert.equal(view.zoom, 0)
    assert.equal(view.width, 512)
    assert.equal(view.factor, 1)
    assert.deepEqual(view.center.map((n) => Math.round(n * 1e6) / 1e6), [0, 0])
  })

  it('doubles the points at zoom 0, where the engine cannot zoom out further', () => {
    const view = renderView({ z: 0, x0: 0, y0: 0, size: 1 })
    assert.equal(view.zoom, 0)
    assert.equal(view.factor, 2)
    assert.equal(view.width, 512)
  })
})

describe('cropOf', () => {
  it('finds each tile in the metatile', () => {
    const meta = { z: 15, x0: 10, y0: 20, size: 2 }
    assert.deepEqual(cropOf({ z: 15, x: 11, y: 21 }, meta, 1, 2), { left: 512, top: 512, width: 512, height: 512 })
  })
})
