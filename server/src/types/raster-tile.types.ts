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
}
