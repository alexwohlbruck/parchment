// Writes the PMTiles fixture both watches' readers are tested against (spec 31l): every tile holds its own
// "z/x/y", and z14 has enough tiles that the archive needs leaf directories.
import { buildArchive } from '../render/src/pmtiles.ts'

const out = process.argv[2] ?? 'android/core/src/test/resources/pmtiles/pack.pmtiles'
const tiles: { z: number; x: number; y: number }[] = [{ z: 0, x: 0, y: 0 }]
for (let x = 1128; x <= 1129; x++) for (let y = 1622; y <= 1623; y++) tiles.push({ z: 12, x, y })
for (let x = 4512; x < 4582; x++) for (let y = 6488; y < 6560; y++) tiles.push({ z: 14, x, y })
const data = new Map(tiles.map((t) => [`${t.z}/${t.x}/${t.y}`, new TextEncoder().encode(`${t.z}/${t.x}/${t.y}`)]))
const archive = buildArchive(tiles.map((t) => ({ ...t, length: data.get(`${t.z}/${t.x}/${t.y}`)!.length })), 'webp')
const file = new Uint8Array(archive.bytes)
file.set(archive.prefix)
for (const t of archive.tiles) file.set(data.get(`${t.z}/${t.x}/${t.y}`)!, t.offset)
await Bun.write(out, file)
console.log(`${out}: ${tiles.length} tiles, ${file.length} bytes`)
