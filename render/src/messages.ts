import type { Format, Metatile } from './tile-math.ts'

export interface RenderJob {
  variant: string
  meta: Metatile
  scale: number
  format: Format
}

export interface EncodedTile {
  x: number
  y: number
  data: Uint8Array
}

export type ToWorker =
  | { type: 'styles'; styles: Record<string, object> }
  | ({ type: 'render'; id: number } & RenderJob)

export type FromWorker =
  | { type: 'ready' }
  | { type: 'done'; id: number; tiles: EncodedTile[]; ms: number }
  | { type: 'error'; id: number; message: string }
