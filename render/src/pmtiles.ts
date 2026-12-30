// PMTiles v3 (https://github.com/protomaps/PMTiles/blob/main/spec/v3/spec.md), uncompressed directories, one entry
// per tile in tile-id order. The archive is never written out whole: its prefix is built from the tiles' lengths
// and the tiles themselves are streamed from the render cache.
import type { Format, Tile } from './tile-math.ts'

export const HEADER_BYTES = 127
const ROOT_MAX_BYTES = 16_384 - HEADER_BYTES
const TILE_TYPE: Record<Format, number> = { png: 2, webp: 4 }
const COMPRESSION_NONE = 1

function rotate(n: number, xy: [number, number], rx: number, ry: number) {
  if (ry !== 0) return
  if (rx === 1) {
    xy[0] = n - 1 - xy[0]
    xy[1] = n - 1 - xy[1]
  }
  const t = xy[0]
  xy[0] = xy[1]
  xy[1] = t
}

/** The tile's position on the Hilbert curve, after every tile of the lower zooms. */
export function tileId({ z, x, y }: Tile): number {
  const before = (4 ** z - 1) / 3
  const n = 2 ** z
  const xy: [number, number] = [x, y]
  let d = 0
  for (let s = n / 2; s >= 1; s /= 2) {
    const rx = (xy[0] & s) > 0 ? 1 : 0
    const ry = (xy[1] & s) > 0 ? 1 : 0
    d += s * s * ((3 * rx) ^ ry)
    rotate(n, xy, rx, ry)
  }
  return before + d
}

export interface Entry {
  tileId: number
  offset: number
  length: number
  runLength: number
}

class Bytes {
  private readonly chunks: number[] = []
  varint(value: number) {
    let v = value
    while (v >= 0x80) {
      this.chunks.push((v % 0x80) | 0x80)
      v = Math.floor(v / 0x80)
    }
    this.chunks.push(v)
  }
  done() {
    return Uint8Array.from(this.chunks)
  }
}

export function serializeDirectory(entries: Entry[]): Uint8Array {
  const out = new Bytes()
  out.varint(entries.length)
  let last = 0
  for (const e of entries) {
    out.varint(e.tileId - last)
    last = e.tileId
  }
  for (const e of entries) out.varint(e.runLength)
  for (const e of entries) out.varint(e.length)
  entries.forEach((e, i) => {
    const prev = entries[i - 1]
    out.varint(prev && e.offset === prev.offset + prev.length ? 0 : e.offset + 1)
  })
  return out.done()
}

function directories(entries: Entry[]): { root: Uint8Array; leaves: Uint8Array } {
  const whole = serializeDirectory(entries)
  if (whole.length <= ROOT_MAX_BYTES) return { root: whole, leaves: new Uint8Array() }
  for (let leafSize = 4_096; ; leafSize *= 2) {
    const rootEntries: Entry[] = []
    const leafParts: Uint8Array[] = []
    let offset = 0
    for (let i = 0; i < entries.length; i += leafSize) {
      const leaf = serializeDirectory(entries.slice(i, i + leafSize))
      rootEntries.push({ tileId: entries[i].tileId, offset, length: leaf.length, runLength: 0 })
      leafParts.push(leaf)
      offset += leaf.length
    }
    const root = serializeDirectory(rootEntries)
    if (root.length <= ROOT_MAX_BYTES) return { root, leaves: concat(leafParts) }
  }
}

function concat(parts: Uint8Array[]): Uint8Array {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0))
  let at = 0
  for (const p of parts) {
    out.set(p, at)
    at += p.length
  }
  return out
}

export interface ArchiveTile extends Tile {
  length: number
}

export interface Archive {
  /** Header, root directory, metadata and leaf directories: everything before the first tile. */
  prefix: Uint8Array
  /** The tiles in file order, each with where its bytes start. */
  tiles: (ArchiveTile & { offset: number })[]
  bytes: number
}

const x2lon = (x: number, z: number) => (x / 2 ** z) * 360 - 180
const y2lat = (y: number, z: number) => {
  const n = Math.PI - (2 * Math.PI * y) / 2 ** z
  return (180 / Math.PI) * Math.atan(Math.sinh(n))
}

/** Lays out an archive of `tiles` (any order) whose bytes are `length` long each. */
export function buildArchive(tiles: ArchiveTile[], format: Format): Archive {
  const sorted = tiles.map((t) => ({ ...t, id: tileId(t) })).sort((a, b) => a.id - b.id)
  let offset = 0
  const entries: Entry[] = []
  const placed = sorted.map((t) => {
    entries.push({ tileId: t.id, offset, length: t.length, runLength: 1 })
    const at = offset
    offset += t.length
    return { z: t.z, x: t.x, y: t.y, length: t.length, offset: at }
  })
  const dataBytes = offset
  const { root, leaves } = directories(entries)
  const metadata = new TextEncoder().encode('{}')
  const rootOffset = HEADER_BYTES
  const metadataOffset = rootOffset + root.length
  const leavesOffset = metadataOffset + metadata.length
  const dataOffset = leavesOffset + leaves.length

  const zooms = sorted.map((t) => t.z)
  const minZoom = Math.min(...zooms)
  const maxZoom = Math.max(...zooms)
  const deepest = sorted.filter((t) => t.z === maxZoom)
  const west = Math.min(...deepest.map((t) => x2lon(t.x, t.z)))
  const east = Math.max(...deepest.map((t) => x2lon(t.x + 1, t.z)))
  const north = Math.max(...deepest.map((t) => y2lat(t.y, t.z)))
  const south = Math.min(...deepest.map((t) => y2lat(t.y + 1, t.z)))

  const header = new DataView(new ArrayBuffer(HEADER_BYTES))
  new TextEncoder().encode('PMTiles').forEach((c, i) => header.setUint8(i, c))
  header.setUint8(7, 3)
  const u64 = (at: number, v: number) => header.setBigUint64(at, BigInt(v), true)
  u64(8, rootOffset)
  u64(16, root.length)
  u64(24, metadataOffset)
  u64(32, metadata.length)
  u64(40, leavesOffset)
  u64(48, leaves.length)
  u64(56, dataOffset)
  u64(64, dataBytes)
  u64(72, sorted.length)
  u64(80, sorted.length)
  u64(88, sorted.length)
  header.setUint8(96, 1)
  header.setUint8(97, COMPRESSION_NONE)
  header.setUint8(98, COMPRESSION_NONE)
  header.setUint8(99, TILE_TYPE[format])
  header.setUint8(100, minZoom)
  header.setUint8(101, maxZoom)
  const e7 = (v: number) => Math.round(v * 1e7)
  header.setInt32(102, e7(west), true)
  header.setInt32(106, e7(south), true)
  header.setInt32(110, e7(east), true)
  header.setInt32(114, e7(north), true)
  header.setUint8(118, maxZoom)
  header.setInt32(119, e7((west + east) / 2), true)
  header.setInt32(123, e7((south + north) / 2), true)

  const prefix = concat([new Uint8Array(header.buffer), root, metadata, leaves])
  return { prefix, tiles: placed.map((t) => ({ ...t, offset: t.offset + dataOffset })), bytes: dataOffset + dataBytes }
}

/** A part of the archive to send: a slice of the prefix, or a slice of one tile. */
export type Piece = { kind: 'prefix'; start: number; end: number } | { kind: 'tile'; index: number; start: number; end: number }

/** What makes up bytes `start`…`end` (inclusive) of `archive`, in order. */
export function piecesOf(archive: Archive, start: number, end: number): Piece[] {
  const pieces: Piece[] = []
  if (start < archive.prefix.length) pieces.push({ kind: 'prefix', start, end: Math.min(end, archive.prefix.length - 1) })
  let lo = 0
  let hi = archive.tiles.length - 1
  while (lo < hi) {
    const mid = (lo + hi + 1) >> 1
    if (archive.tiles[mid].offset <= start) lo = mid
    else hi = mid - 1
  }
  for (let i = lo; i < archive.tiles.length; i++) {
    const t = archive.tiles[i]
    if (t.offset > end) break
    const last = t.offset + t.length - 1
    if (last < start || t.length === 0) continue
    pieces.push({ kind: 'tile', index: i, start: Math.max(start, t.offset) - t.offset, end: Math.min(end, last) - t.offset })
  }
  return pieces
}

/** `bytes=a-b`, `bytes=a-` or `bytes=-n` against `size`; null for anything else or out of range. */
export function parseRange(header: string | undefined, size: number): { start: number; end: number } | null {
  const m = /^bytes=(\d*)-(\d*)$/.exec(header?.trim() ?? '')
  if (!m || (!m[1] && !m[2])) return null
  if (!m[1]) {
    const n = Number(m[2])
    return n > 0 ? { start: Math.max(0, size - n), end: size - 1 } : null
  }
  const start = Number(m[1])
  const end = m[2] ? Math.min(Number(m[2]), size - 1) : size - 1
  return start <= end && start < size ? { start, end } : null
}
