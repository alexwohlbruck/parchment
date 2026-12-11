/**
 * Writes a PMTiles v3 archive (https://github.com/protomaps/PMTiles/blob/main/spec/v3/spec.md)
 * small enough for a single root directory. The protomaps JS package only reads
 * archives; its tile ids and header parser are used here and in the test.
 */
import { gzipSync } from 'node:zlib'
import { zxyToTileId, Compression, TileType } from 'pmtiles'

const HEADER_BYTES = 127
const ROOT_DIRECTORY_LIMIT = 16384 - HEADER_BYTES

export interface PmTile {
  z: number
  x: number
  y: number
  /** Stored as given; `tileCompression` says how it is encoded. */
  data: Uint8Array
}

export interface PmTilesOptions {
  tileType: TileType
  tileCompression: Compression
  metadata: Record<string, unknown>
  /** West, south, east, north. */
  bounds?: [number, number, number, number]
}

interface Entry {
  tileId: number
  offset: number
  length: number
  runLength: number
}

function writeVarint(out: number[], value: number) {
  while (value >= 0x80) {
    out.push((value % 0x80) | 0x80)
    value = Math.floor(value / 0x80)
  }
  out.push(value)
}

function directoryBytes(entries: Entry[]): Uint8Array {
  const out: number[] = []
  writeVarint(out, entries.length)
  let last = 0
  for (const e of entries) {
    writeVarint(out, e.tileId - last)
    last = e.tileId
  }
  for (const e of entries) writeVarint(out, e.runLength)
  for (const e of entries) writeVarint(out, e.length)
  entries.forEach((e, i) => {
    const prev = entries[i - 1]
    writeVarint(out, i > 0 && e.offset === prev.offset + prev.length ? 0 : e.offset + 1)
  })
  return Uint8Array.from(out)
}

/** Gzip with the OS byte pinned to "unknown", which zlib otherwise sets per platform. */
function gzip(data: Uint8Array): Uint8Array {
  const out = new Uint8Array(gzipSync(data, { level: 9 }))
  out[9] = 255
  return out
}

/**
 * Tiles are clustered in tile-id order, identical contents stored once, and
 * consecutive repeats folded into one entry's run length.
 */
export function writePmTiles(tiles: PmTile[], options: PmTilesOptions): Uint8Array {
  const sorted = tiles
    .map(t => ({ ...t, tileId: zxyToTileId(t.z, t.x, t.y) }))
    .sort((a, b) => a.tileId - b.tileId)
  if (!sorted.length) throw new Error('No tiles to write')

  const chunks: Uint8Array[] = []
  const stored = new Map<string, { offset: number; length: number }>()
  const entries: Entry[] = []
  let size = 0
  for (const tile of sorted) {
    const key = Buffer.from(tile.data).toString('base64')
    let at = stored.get(key)
    if (!at) {
      at = { offset: size, length: tile.data.length }
      stored.set(key, at)
      chunks.push(tile.data)
      size += tile.data.length
    }
    const last = entries.at(-1)
    if (last && last.offset === at.offset && last.tileId + last.runLength === tile.tileId) last.runLength++
    else entries.push({ tileId: tile.tileId, offset: at.offset, length: at.length, runLength: 1 })
  }

  const root = gzip(directoryBytes(entries))
  if (root.length > ROOT_DIRECTORY_LIMIT) throw new Error(`Root directory is ${root.length} bytes; leaf directories are not supported`)
  const metadata = gzip(new TextEncoder().encode(JSON.stringify(options.metadata)))

  const zooms = sorted.map(t => t.z)
  const [west, south, east, north] = options.bounds ?? [-180, -85.0511287798066, 180, 85.0511287798066]
  const header = new DataView(new ArrayBuffer(HEADER_BYTES))
  new TextEncoder().encode('PMTiles').forEach((c, i) => header.setUint8(i, c))
  header.setUint8(7, 3)
  const u64 = (at: number, v: number) => header.setBigUint64(at, BigInt(v), true)
  const rootOffset = HEADER_BYTES
  const metadataOffset = rootOffset + root.length
  const dataOffset = metadataOffset + metadata.length
  u64(8, rootOffset)
  u64(16, root.length)
  u64(24, metadataOffset)
  u64(32, metadata.length)
  u64(40, dataOffset)
  u64(48, 0)
  u64(56, dataOffset)
  u64(64, size)
  u64(72, sorted.length)
  u64(80, entries.length)
  u64(88, chunks.length)
  header.setUint8(96, 1)
  header.setUint8(97, Compression.Gzip)
  header.setUint8(98, options.tileCompression)
  header.setUint8(99, options.tileType)
  header.setUint8(100, Math.min(...zooms))
  header.setUint8(101, Math.max(...zooms))
  const e7 = (deg: number) => Math.round(deg * 1e7)
  header.setInt32(102, e7(west), true)
  header.setInt32(106, e7(south), true)
  header.setInt32(110, e7(east), true)
  header.setInt32(114, e7(north), true)
  header.setUint8(118, Math.min(...zooms))
  header.setInt32(119, e7((west + east) / 2), true)
  header.setInt32(123, e7((south + north) / 2), true)

  const out = new Uint8Array(dataOffset + size)
  out.set(new Uint8Array(header.buffer), 0)
  out.set(root, rootOffset)
  out.set(metadata, metadataOffset)
  let at = dataOffset
  for (const chunk of chunks) {
    out.set(chunk, at)
    at += chunk.length
  }
  return out
}
