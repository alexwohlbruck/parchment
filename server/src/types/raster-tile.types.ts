/** `GET /tiles/raster/manifest`: where the watch map's raster tiles live (spec 31i). */
export interface RasterManifest {
  /** The watch styles' hash plus Barrelman's data epoch; part of every tile path. */
  version: string
  variants: string[]
  tileSize: number
  scales: number[]
  minZoom: number
  maxZoom: number
  template: string
  /** Hex colour per variant, drawn where no tile has loaded yet. */
  background: Record<string, string>
  attribution: string
  /** Each credit the tiles need, one per line on the watch's map data sheet. */
  credits: string[]
}

export type RasterPackStatus = 'queued' | 'rendering' | 'ready' | 'failed'

/** `GET /tiles/raster/packs/:packId`: how far an offline pack is (spec 31l). */
export interface RasterPackInfo {
  status: RasterPackStatus
  /** 0–1, tiles rendered of the pack's total. */
  progress: number
  /** The archive's size once ready, else null. */
  bytes: number | null
  /** The manifest version its tiles were drawn from. */
  version: string
}
