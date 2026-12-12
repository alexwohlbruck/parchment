import { createHash } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { join } from 'node:path'

/** `manifest.json`'s `watchStyles`, written by `web/scripts/export-map-styles.ts`. */
export type WatchStyleFiles = Record<string, { style: string; background: string | null }>

export interface WatchStyles {
  version: string
  variants: Record<string, { style: object; background: string | null }>
}

export interface Origins {
  /** The web origin serving `/styles/v1`, fonts and sprites. */
  assets: string
  /** Where `{{tiles}}` points: Barrelman's `/tiles`. */
  tiles: string
  /** An export on disk to read the manifest and styles from instead of the web origin. */
  stylesDir?: string
}

const STYLE_PATH = '/styles/v1'

/** Changes with any watch style file or with a data import, so old tiles are never served as current. */
export function styleVersion(files: WatchStyleFiles, dataEpoch: string): string {
  const parts = Object.keys(files).sort().map((key) => `${key}=${files[key].style}`)
  return createHash('sha256').update([...parts, `epoch=${dataEpoch}`].join('\n')).digest('hex').slice(0, 12)
}

export function withOrigins(text: string, origins: Origins): object {
  return JSON.parse(text.replaceAll('{{tiles}}', origins.tiles).replaceAll('{{assets}}', origins.assets))
}

export async function loadWatchStyles(origins: Origins, dataEpoch: string, fetchImpl: typeof fetch = fetch): Promise<WatchStyles> {
  const get = async (path: string) => {
    if (origins.stylesDir) return readFile(join(origins.stylesDir, path), 'utf8')
    const res = await fetchImpl(`${origins.assets}${STYLE_PATH}/${path}`)
    if (!res.ok) throw new Error(`${res.status} fetching ${path}`)
    return res.text()
  }
  const files: WatchStyleFiles | undefined = JSON.parse(await get('manifest.json')).watchStyles
  if (!files || !Object.keys(files).length) throw new Error('The style manifest lists no watch styles')
  const variants: WatchStyles['variants'] = {}
  for (const [key, { style, background }] of Object.entries(files)) {
    variants[key] = { style: withOrigins(await get(style), origins), background }
  }
  return { version: styleVersion(files, dataEpoch), variants }
}
