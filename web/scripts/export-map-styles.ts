#!/usr/bin/env bun
/**
 * Exports every basemap variant as static files the native apps bundle and
 * refresh: styles with placeholder origins, the watch raster styles (31i), baked sprites, the globe tiles, the
 * overlays, the settings search index, the gridded cities and the manifest. See
 * `docs/native/features/03-basemap.md`, `09-layers.md` and `11-settings.md`.
 *
 *   bun run export:styles            write web/public/styles/v1/
 *   bun run export:styles --check    list what MapLibre Native would drop from any variant or overlay, and fail if anything
 *                                    (--native <dir>, default ~/Documents/code/maplibre-native)
 */
import { execSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { mkdir, readFile, readdir, rm, writeFile } from 'node:fs/promises'
import { homedir } from 'node:os'
import { join, relative, resolve } from 'node:path'
import { Canvas } from '@napi-rs/canvas'
import sharp from 'sharp'
import { Compression, TileType } from 'pmtiles'
import type { StyleSpecification } from 'maplibre-gl'
import { buildMapStyle, buildSatelliteStyle } from '@/lib/map-style/build'
import { buildTileUrl } from '@/lib/map-style/tile-urls'
import { deckPalette } from '@/lib/map-decks/deck-palette'
import { BRIDGE_DECK_TILES, DETAIL_SOURCE, TUNNEL_CUT_TILES, objectLabelAnchor } from '@/lib/map-style/detail-layers'
import { setBarrelmanBuildingsReady } from '@/lib/map-style/barrelman-buildings'
import { buildings3dPaint } from '@/lib/map-style/building-paint'
import { chartPattern } from '@/lib/map-style/chart-engraving'
import { themeEngraved } from '@/lib/map-style/themes'
import { GLOBE_SOURCE } from '@/lib/map-style/globe-layers'
import { INDOOR_LAYER_PREFIX, indoorImage } from '@/lib/map-style/indoor-layers'
import { basemapGroup, labelGroups, layerGroups } from '@/lib/map-style/layer-groups'
import { ISOLATED_COLLISION_LAYERS } from '@/lib/map-style/poi-dots'
import { TERRAIN_EXAGGERATION, TERRAIN_SHADING, TERRAIN_SOURCE_ID, terrainSource } from '@/lib/map-style/terrain'
import { composeBadge, parseBadgeName } from '@/lib/map-style/poi-badge'
import {
  POI_BADGE_METRICS,
  categoryColors,
  poiBadgeColorsFile,
  landmarksFile,
  shadingFile,
  shadowModesFile,
  spriteKey,
  styleVariants,
  variantKey,
  withPlaceholders,
  type StyleVariant,
} from '@/lib/map-style/style-export'
import { WATCH_BASE, WATCH_MONO, WATCH_VARIANTS, watchBackground, watchMonoStyle, watchStyle } from '@/lib/map-style/watch-style'
import { OUTDOORS_VARIANTS, outdoorsStyle } from '@/lib/map-style/outdoors-style'
import { slotAnchors } from '@/lib/map/style/layer-slots'
import { PREVIEW_PATHS, hexAppearances } from '@/lib/layers/layer-appearances'
import { overlayConfigurations } from '@/lib/layers/overlay-layers'
import { TEMPORAL_LAYERS } from '@/lib/map-time/temporal-layers'
import { settingsIndex } from '@/lib/settings/settings-index'
import { portolanLayersFile } from '@/lib/transit/portolan/portolan-export'
import { GRIDDED_CITIES } from '@/lib/geo/gridded-cities'
import { themeHslToHex } from '@/lib/color/color-convert'
import { DEFAULT_ACCENT_COLOR } from '@/lib/theme/themes'
import type { FlavorId } from '@/lib/map-style/tokens'
import { MAP_STYLE_IDS, MAP_STYLE_NAMES, type Layer } from '@/types/map.types'
import { categoryPalette } from '@server/lib/category/category-palette'
import { DEFAULT_LAYER_TEMPLATES } from '@server/constants/default-layers'
import { packSprite, spritePng } from './lib/sprite-sheet.mjs'
import { styleImageNames } from './lib/style-images'
import { writePmTiles } from './lib/pmtiles'
import { checkNative, loadNativeSpec } from './lib/native-check'
import { selectedPinImages } from './lib/selected-pin'

const WEB = resolve(import.meta.dir, '..')
const OUT = join(WEB, 'public/styles/v1')
const BASE_SPRITE = join(WEB, 'public/sprites/parchment')
const GLOBE_TILES = join(WEB, 'public/globe/v2/vector')
const THEMES_CSS = join(WEB, 'src/styles/themes.css')
const RATIOS = [1, 2]
/** Never fetched: every URL under it becomes `{{tiles}}`. */
const TILE_SERVER = 'https://tiles.invalid'
const MANIFEST_SCHEMA = 1

// The chart and indoor images draw onto an OffscreenCanvas in the browser.
;(globalThis as any).OffscreenCanvas ??= Canvas

const hash = (...parts: Uint8Array[]) => {
  const h = createHash('sha256')
  for (const p of parts) h.update(p)
  return h.digest('hex').slice(0, 12)
}
const json = (value: unknown) => Buffer.from(JSON.stringify(value))
const pretty = (value: unknown) => Buffer.from(`${JSON.stringify(value, null, 2)}\n`)

function buildStyles(): Map<StyleVariant, StyleSpecification> {
  setBarrelmanBuildingsReady(true, 'detail')
  return new Map(
    styleVariants().map(variant => {
      const options = {
        tileServerUrl: TILE_SERVER,
        theme: variant.flavor,
        mapStyle: variant.mapStyle,
        poiStyle: variant.poiStyle,
        hdRoads: variant.hdRoads,
        categoryColors: categoryColors(categoryPalette, variant.flavor),
        decks: false,
      }
      const style =
        variant.basemap === 'standard'
          ? buildMapStyle(options)
          : buildSatelliteStyle({ ...options, hybrid: variant.basemap === 'hybrid', imagery: [] })
      style.metadata = {
        ...(style.metadata as object),
        ...(variant.basemap === 'standard'
          ? {
              'parchment:deck-palette': deckPalette(variant.flavor, variant.mapStyle),
              'parchment:object-anchor': objectLabelAnchor(style.layers),
            }
          : {}),
        'parchment:slots': slotAnchors(style.layers),
      }
      return [variant, style]
    }),
  )
}

/** The default accent's `--primary` in each flavor, as the web paints street imagery with it. */
async function defaultPrimary(): Promise<Record<FlavorId, string>> {
  const css = await readFile(THEMES_CSS, 'utf8')
  const primary = (selector: string) => {
    const block = css.match(new RegExp(`^${selector.replaceAll('.', '\\.')}\\s*\\{([^}]*)\\}`, 'm'))?.[1]
    const value = block?.match(/--primary:\s*([^;]+);/)?.[1]
    const hex = value && themeHslToHex(`hsl(${value})`)
    if (!hex) throw new Error(`No --primary for ${selector} in ${THEMES_CSS}`)
    return hex
  }
  const theme = `.theme-${DEFAULT_ACCENT_COLOR}`
  return { light: primary(theme), dark: primary(`${theme}.dark`) }
}

/** Every default template drawn as a MapLibre overlay, in both flavors, placeholders kept. */
async function overlaysFile() {
  return overlayConfigurations(DEFAULT_LAYER_TEMPLATES as unknown as (Layer & { templateId: string })[], await defaultPrimary())
}

/** The overlays as one style, to bake their images into the sprites and check them like the basemap. */
function overlayStyle(overlays: Awaited<ReturnType<typeof overlaysFile>>): StyleSpecification {
  return { version: 8, sources: {}, layers: Object.values(overlays).flatMap(o => [o.light, o.dark]) } as StyleSpecification
}

type SpriteEntry = { x: number; y: number; width: number; height: number; [meta: string]: unknown }
type Sheet = { width: number; data: Buffer; manifest: Record<string, SpriteEntry> }

async function loadBaseSprite(ratio: number): Promise<Sheet> {
  const suffix = ratio === 1 ? '' : `@${ratio}x`
  const manifest = JSON.parse(await readFile(`${BASE_SPRITE}${suffix}.json`, 'utf8'))
  const { data, info } = await sharp(`${BASE_SPRITE}${suffix}.png`).ensureAlpha().raw().toBuffer({ resolveWithObject: true })
  return { width: info.width, data, manifest }
}

function crop(sheet: Sheet, { x, y, width, height }: SpriteEntry): Uint8Array {
  const out = new Uint8Array(width * height * 4)
  for (let row = 0; row < height; row++) {
    const from = ((y + row) * sheet.width + x) * 4
    out.set(sheet.data.subarray(from, from + width * 4), row * width * 4)
  }
  return out
}

type RuntimeImage = { width: number; height: number; data: Uint8Array; meta: Record<string, unknown> }
/** Map styles share most of their images, and a badge is slow to compose. */
const drawn = new Map<string, RuntimeImage | null>()

function runtimeImage(name: string, base: Sheet, ratio: number): RuntimeImage | null {
  const key = `${ratio}|${name}`
  if (!drawn.has(key)) drawn.set(key, drawRuntimeImage(name, base, ratio))
  return drawn.get(key)!
}

/** An image the web adds at runtime, drawn the same way at `ratio`; null for a name nothing draws. */
function drawRuntimeImage(name: string, base: Sheet, ratio: number): RuntimeImage | null {
  const badge = parseBadgeName(name)
  if (badge) {
    const art = base.manifest[badge.art]
    if (!art) return null
    const composed = composeBadge({ width: art.width, height: art.height, data: crop(base, art), pixelRatio: ratio }, badge)
    return { width: composed.width, height: composed.height, data: composed.data, meta: { pixelRatio: composed.pixelRatio, sdf: false } }
  }
  const image = chartPattern(name, ratio) ?? indoorImage(name, ratio)
  if (!image) return null
  return { width: image.image.width, height: image.image.height, data: new Uint8Array(image.image.data.buffer), meta: { sdf: false, ...image.options } }
}

/** The base sheet, repacked with every runtime image the given styles can name, plus `extra`. */
async function bakeSprite(base: Sheet, names: string[], ratio: number, extra: RuntimeImage & { name: string }) {
  const boxes = new Map<string, string[]>()
  for (const [name, entry] of Object.entries(base.manifest)) {
    const box = `${entry.x},${entry.y},${entry.width},${entry.height}`
    boxes.set(box, [...(boxes.get(box) ?? []), name])
  }
  const images = [...boxes.values()].map(([name]) => {
    const { x, y, width, height, ...meta } = base.manifest[name]
    return { name, width, height, data: crop(base, base.manifest[name]), meta }
  })
  images.push(extra)
  const unresolved: string[] = []
  for (const name of names) {
    if (base.manifest[name]) continue
    const image = runtimeImage(name, base, ratio)
    if (image) images.push({ name, ...image })
    else unresolved.push(name)
  }

  const sheet = packSprite(images)
  for (const [first, ...aliases] of boxes.values()) for (const alias of aliases) sheet.manifest[alias] = sheet.manifest[first]
  const manifest = Object.fromEntries(Object.keys(sheet.manifest).sort().map(k => [k, sheet.manifest[k]]))
  return { png: await spritePng(sheet), json: pretty(manifest), added: images.length - boxes.size - 1, unresolved }
}

async function globeArchive(attribution: string): Promise<Uint8Array> {
  const tiles = []
  for (const z of await readdir(GLOBE_TILES)) {
    for (const x of await readdir(join(GLOBE_TILES, z))) {
      for (const file of await readdir(join(GLOBE_TILES, z, x))) {
        const data = new Uint8Array(await readFile(join(GLOBE_TILES, z, x, file)))
        tiles.push({ z: Number(z), x: Number(x), y: Number(file.split('.')[0]), data })
      }
    }
  }
  return writePmTiles(tiles, { tileType: TileType.Mvt, tileCompression: Compression.Gzip, metadata: { name: 'globe', attribution } })
}

function layerGroupsFile(styles: StyleSpecification[]) {
  const indoor = new Set<string>()
  for (const style of styles) for (const l of style.layers) if (l.id.startsWith(INDOOR_LAYER_PREFIX)) indoor.add(l.id)
  return {
    labels: labelGroups,
    clickable: { poi: layerGroups.poi },
    basemap: Object.fromEntries(Object.keys(layerGroups).flatMap(name => {
      const ids = basemapGroup(name)
      return ids ? [[name, ids]] : []
    })),
    indoor: [...indoor],
  }
}

function controlsFile() {
  return {
    buildings3d: { layer: layerGroups.building3d, on: buildings3dPaint(true), off: buildings3dPaint(false) },
    isolatedCollisionLayers: ISOLATED_COLLISION_LAYERS,
    decks: { detailSource: DETAIL_SOURCE, deckSourceLayer: BRIDGE_DECK_TILES, tileParam: 'decks=1' },
    tunnels: { tiles: buildTileUrl('{{tiles}}', TUNNEL_CUT_TILES) },
    terrain3d: {
      sourceId: TERRAIN_SOURCE_ID,
      source: terrainSource(),
      // Older iOS clients require the scale field even though terrain is always life-size.
      terrain: { source: TERRAIN_SOURCE_ID, exaggeration: TERRAIN_EXAGGERATION, shading: TERRAIN_SHADING },
    },
    shading: shadingFile(),
    shadowModes: shadowModesFile(),
    layerAppearances: { paths: PREVIEW_PATHS, groups: hexAppearances() },
    temporalLayers: TEMPORAL_LAYERS,
    globeSky: { hiddenStyles: MAP_STYLE_IDS.filter(themeEngraved) },
    landmarks: landmarksFile(),
  }
}

function settingsIndexFile() {
  if (settingsIndex.some(page => page.pageId === 'developer')) throw new Error('The DEV-only Developer page would ship')
  return settingsIndex.map(({ pageId, permissions, admin, sections }) => ({
    pageId,
    permissions,
    admin,
    sections: sections.map(({ id, titleKey, descriptionKey, keywords, items }) => ({ id, titleKey, descriptionKey, keywords, items })),
  }))
}

function commit(): string {
  if (process.env.COMMIT_REF) return process.env.COMMIT_REF
  try {
    return execSync('git rev-parse HEAD', { cwd: WEB, stdio: ['ignore', 'pipe', 'ignore'] }).toString().trim()
  } catch {
    return 'unknown'
  }
}

async function exportStyles() {
  const built = buildStyles()
  const overlays = await overlaysFile()
  await rm(OUT, { recursive: true, force: true })
  await mkdir(OUT, { recursive: true })
  const written = new Map<string, number>()
  const write = async (name: string, data: Uint8Array) => {
    await writeFile(join(OUT, name), data)
    written.set(name, data.length)
  }

  const files: Record<string, string> = {}
  const addFile = async (logical: string, data: Uint8Array) => {
    const [stem, ext] = [logical.slice(0, logical.lastIndexOf('.')), logical.slice(logical.lastIndexOf('.'))]
    const name = `${stem}.${hash(data)}${ext}`
    await write(name, data)
    files[logical] = name
  }

  const globe: any = [...built.values()][0].sources[GLOBE_SOURCE]
  await addFile('globe.pmtiles', await globeArchive(globe.attribution))

  const bases = await Promise.all(RATIOS.map(loadBaseSprite))
  const pins = await selectedPinImages(RATIOS)
  const sprites: Record<string, string> = {}
  const bySprite = new Map<string, StyleVariant[]>()
  for (const variant of built.keys()) bySprite.set(spriteKey(variant), [...(bySprite.get(spriteKey(variant)) ?? []), variant])
  for (const [key, variants] of bySprite) {
    const named = styleImageNames([...variants.map(v => built.get(v)!), overlayStyle(overlays)], Object.keys(bases[0].manifest))
    const names = [...named.keys()].sort()
    const baked = await Promise.all(bases.map((base, i) => bakeSprite(base, names, RATIOS[i], pins[i])))
    const id = `sprite-${key}.${hash(...baked.flatMap(b => [b.json, b.png]))}`
    for (const [i, b] of baked.entries()) {
      const suffix = RATIOS[i] === 1 ? '' : `@${RATIOS[i]}x`
      await write(`${id}${suffix}.json`, b.json)
      await write(`${id}${suffix}.png`, b.png)
    }
    sprites[key] = id
    const unresolved = baked[0].unresolved.filter(n => named.get(n) && !parseBadgeName(n))
    console.log(`${id}: +${baked[0].added} runtime images${unresolved.length ? `; nothing draws ${unresolved.join(', ')}` : ''}`)
  }

  const styles: Record<string, string> = {}
  for (const [variant, style] of built) {
    const data = json(withPlaceholders(style, { tileServerUrl: TILE_SERVER, sprite: sprites[spriteKey(variant)], globeFile: files['globe.pmtiles'] }))
    if (data.includes(TILE_SERVER) || data.includes('globe://')) throw new Error(`${variant.key} still names an origin`)
    const name = `${variant.key}.${hash(data)}.json`
    await write(name, data)
    styles[variant.key] = name
  }

  const watchStyles: Record<string, { style: string; background: string | null }> = {}
  const watchBases = new Map<FlavorId, [StyleVariant, StyleSpecification]>()
  const writeWatchStyle = async (key: string, variant: StyleVariant, style: StyleSpecification) => {
    const data = json(withPlaceholders(style, { tileServerUrl: TILE_SERVER, sprite: sprites[spriteKey(variant)], globeFile: files['globe.pmtiles'] }))
    const name = `${key}.${hash(data)}.json`
    await write(name, data)
    watchStyles[key] = { style: name, background: watchBackground(style) }
  }
  for (const { key, flavor } of WATCH_VARIANTS) {
    const [variant, style] = [...built].find(([v]) => v.key === variantKey({ basemap: 'standard', flavor, ...WATCH_BASE }))!
    const flat = watchStyle(style, `Parchment ${key}`)
    watchBases.set(flavor, [variant, flat])
    await writeWatchStyle(key, variant, flat)
  }
  const [darkVariant, darkFlat] = watchBases.get('dark')!
  const { sprite: _sprite, ...mono } = withPlaceholders(watchMonoStyle(darkFlat, `Parchment ${WATCH_MONO}`), { tileServerUrl: TILE_SERVER, sprite: sprites[spriteKey(darkVariant)], globeFile: files['globe.pmtiles'] })
  const monoName = `${WATCH_MONO}.${hash(json(mono))}.json`
  await write(monoName, json(mono))
  const vectorWatchStyles = { [WATCH_MONO]: monoName }
  for (const { key, flavor, unit } of OUTDOORS_VARIANTS) {
    const [variant, flat] = watchBases.get(flavor)!
    await writeWatchStyle(key, variant, outdoorsStyle(flat, { name: `Parchment ${key}`, flavor, unit, tileServerUrl: TILE_SERVER }))
  }

  await addFile('layer-groups.json', pretty(layerGroupsFile([...built.values()])))
  await addFile('controls.json', pretty(controlsFile()))
  await addFile('overlays.json', json(overlays))
  await addFile('portolan-layers.json', json(portolanLayersFile(Object.fromEntries([...built].map(([v, style]) => [v.key, style.layers])))))
  await addFile('settings-index.json', pretty(settingsIndexFile()))
  await addFile('gridded-cities.json', pretty(GRIDDED_CITIES))
  await addFile('poi-badge-colors.json', pretty(poiBadgeColorsFile(categoryPalette)))
  await addFile('poi-badge-metrics.json', pretty(POI_BADGE_METRICS))
  await write('manifest.json', pretty({ schema: MANIFEST_SCHEMA, commit: commit(), styleNames: MAP_STYLE_NAMES, styles, watchStyles, vectorWatchStyles, sprites, files }))

  let total = 0
  for (const [name, size] of [...written].sort()) {
    total += size
    console.log(`${(size / 1024).toFixed(1).padStart(9)} KB  ${name}`)
  }
  console.log(`${(total / 1024 / 1024).toFixed(2).padStart(9)} MB  ${relative(process.cwd(), OUT)}/ (${written.size} files)`)
}

async function check() {
  const flag = process.argv.indexOf('--native')
  const dir = flag > 0 ? process.argv[flag + 1] : join(homedir(), 'Documents/code/maplibre-native')
  const native = await loadNativeSpec(dir)
  const built = buildStyles()
  const styles = new Map([...built].map(([v, s]) => [v.key, s]))
  styles.set('overlays', overlayStyle(await overlaysFile()))
  const findings = checkNative(styles, native)
  if (!native.operators) console.warn(`Expression operators not checked: no parser sources under ${dir}`)
  for (const f of findings) {
    const scope = f.variants.size === styles.size ? 'every variant' : `${f.variants.size}/${styles.size} variants`
    console.log(`${f.what}  [${scope}]\n    ${[...f.layers].join(', ')}`)
  }
  console.log(findings.length ? `\n${findings.length} unsupported by MapLibre Native at ${dir}` : 'Every layer is supported by MapLibre Native')
  if (findings.length) process.exit(1)
}

;(process.argv.includes('--check') ? check() : exportStyles()).catch(err => {
  console.error(err)
  process.exit(1)
})
