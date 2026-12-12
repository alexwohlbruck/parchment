import { describe, it } from 'node:test'
import assert from 'node:assert/strict'
import { HEADER_BYTES, buildArchive, parseRange, piecesOf, tileId, type Archive } from './pmtiles.ts'
import type { Tile } from './tile-math.ts'

function varints(bytes: Uint8Array, at: { i: number }) {
  return () => {
    let value = 0
    let shift = 1
    for (;;) {
      const b = bytes[at.i++]
      value += (b & 0x7f) * shift
      if (b < 0x80) return value
      shift *= 128
    }
  }
}

function readDirectory(bytes: Uint8Array) {
  const next = varints(bytes, { i: 0 })
  const n = next()
  const entries = Array.from({ length: n }, () => ({ tileId: 0, runLength: 0, length: 0, offset: 0 }))
  let last = 0
  for (const e of entries) e.tileId = last += next()
  for (const e of entries) e.runLength = next()
  for (const e of entries) e.length = next()
  entries.forEach((e, i) => {
    const v = next()
    e.offset = v === 0 && i > 0 ? entries[i - 1].offset + entries[i - 1].length : v - 1
  })
  return entries
}

/** Reads a tile out of a whole archive the way a PMTiles client does: header, root, then a leaf if needed. */
function lookup(file: Uint8Array, tile: Tile): Uint8Array | null {
  const view = new DataView(file.buffer, file.byteOffset)
  const u64 = (at: number) => Number(view.getBigUint64(at, true))
  const id = tileId(tile)
  let dir = readDirectory(file.subarray(u64(8), u64(8) + u64(16)))
  for (let depth = 0; depth < 3; depth++) {
    const entry = dir.filter((e) => e.tileId <= id).at(-1)
    if (!entry) return null
    if (entry.runLength === 0) {
      const at = u64(40) + entry.offset
      dir = readDirectory(file.subarray(at, at + entry.length))
      continue
    }
    if (id >= entry.tileId + entry.runLength) return null
    const at = u64(56) + entry.offset
    return file.subarray(at, at + entry.length)
  }
  return null
}

function assemble(archive: Archive, data: (t: Tile) => Uint8Array): Uint8Array {
  const out = new Uint8Array(archive.bytes)
  out.set(archive.prefix)
  for (const t of archive.tiles) out.set(data(t), t.offset)
  return out
}

const bytesFor = (t: Tile) => new TextEncoder().encode(`${t.z}/${t.x}/${t.y}`)

describe('tileId', () => {
  it('follows the spec’s Hilbert order', () => {
    assert.equal(tileId({ z: 0, x: 0, y: 0 }), 0)
    assert.deepEqual([[0, 0], [0, 1], [1, 1], [1, 0]].map(([x, y]) => tileId({ z: 1, x, y })), [1, 2, 3, 4])
    assert.equal(tileId({ z: 2, x: 0, y: 0 }), 5)
    assert.equal(tileId({ z: 12, x: 3423, y: 1763 }), 19078479)
  })
})

describe('buildArchive', () => {
  const tiles: Tile[] = []
  for (let x = 0; x < 4; x++) for (let y = 0; y < 4; y++) tiles.push({ z: 2, x, y })
  tiles.push({ z: 1, x: 1, y: 0 })

  it('writes a v3 header that points at every section', () => {
    const archive = buildArchive(tiles.map((t) => ({ ...t, length: bytesFor(t).length })), 'webp')
    const file = assemble(archive, bytesFor)
    const view = new DataView(file.buffer)
    assert.equal(new TextDecoder().decode(file.subarray(0, 7)), 'PMTiles')
    assert.equal(file[7], 3)
    assert.equal(Number(view.getBigUint64(8, true)), HEADER_BYTES)
    assert.equal(Number(view.getBigUint64(72, true)), tiles.length)
    assert.equal(file[99], 4)
    assert.equal(file[100], 1)
    assert.equal(file[101], 2)
    assert.equal(Number(view.getBigUint64(56, true)) + Number(view.getBigUint64(64, true)), archive.bytes)
  })

  it('finds every tile, and none it doesn’t hold', () => {
    const file = assemble(buildArchive(tiles.map((t) => ({ ...t, length: bytesFor(t).length })), 'png'), bytesFor)
    for (const t of tiles) assert.deepEqual(lookup(file, t), bytesFor(t))
    assert.equal(lookup(file, { z: 1, x: 0, y: 0 }), null)
    assert.equal(lookup(file, { z: 3, x: 0, y: 0 }), null)
  })

  it('moves to leaf directories when the root would pass 16 KB', () => {
    const many: Tile[] = []
    for (let x = 0; x < 120; x++) for (let y = 0; y < 100; y++) many.push({ z: 14, x: 4000 + x, y: 6000 + y })
    const archive = buildArchive(many.map((t) => ({ ...t, length: bytesFor(t).length })), 'webp')
    const file = assemble(archive, bytesFor)
    assert.ok(Number(new DataView(file.buffer).getBigUint64(48, true)) > 0)
    assert.ok(Number(new DataView(file.buffer).getBigUint64(16, true)) <= 16_384 - HEADER_BYTES)
    for (const t of [many[0], many[5_000], many.at(-1)!]) assert.deepEqual(lookup(file, t), bytesFor(t))
  })
})

describe('piecesOf', () => {
  const archive = buildArchive([{ z: 1, x: 0, y: 0, length: 10 }, { z: 1, x: 0, y: 1, length: 20 }], 'webp')
  const first = archive.tiles[0].offset

  it('splits a range across the prefix and the tiles it touches', () => {
    assert.deepEqual(piecesOf(archive, 0, archive.bytes - 1), [
      { kind: 'prefix', start: 0, end: archive.prefix.length - 1 },
      { kind: 'tile', index: 0, start: 0, end: 9 },
      { kind: 'tile', index: 1, start: 0, end: 19 },
    ])
  })

  it('resumes from the middle of a tile', () => {
    assert.deepEqual(piecesOf(archive, first + 5, first + 12), [
      { kind: 'tile', index: 0, start: 5, end: 9 },
      { kind: 'tile', index: 1, start: 0, end: 2 },
    ])
  })
})

describe('parseRange', () => {
  it('reads the forms a resumed download sends', () => {
    assert.deepEqual(parseRange('bytes=100-', 1000), { start: 100, end: 999 })
    assert.deepEqual(parseRange('bytes=0-99', 1000), { start: 0, end: 99 })
    assert.deepEqual(parseRange('bytes=-10', 1000), { start: 990, end: 999 })
    assert.deepEqual(parseRange('bytes=900-5000', 1000), { start: 900, end: 999 })
  })

  it('refuses ranges past the end or not in bytes', () => {
    assert.equal(parseRange('bytes=1000-', 1000), null)
    assert.equal(parseRange('items=0-1', 1000), null)
    assert.equal(parseRange('bytes=5-2', 1000), null)
  })
})
