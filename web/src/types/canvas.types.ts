/**
 * Canvases — user-built maps (client types).
 *
 * `scheme` governs the whole record. A `server-key` canvas stores its name and
 * layer stack in cleartext columns, so it can be made on a device with no
 * identity key and shared by link later; a `user-e2ee` canvas stores both in
 * envelopes only the owner's devices can open. Whichever side is in use, the
 * client works with the same shape — `name`, `description`, `body` — and the
 * service decides what actually goes on the wire.
 *
 * A canvas is an ordered stack of layers, drawn bottom-first. The union below
 * is the extension point: every kind of thing a canvas can hold is one arm of
 * it, and the renderer, the editor and the storage layer all switch on `kind`.
 */

import type { EncryptionScheme } from '@/types/library.types'
import type { AnnotationTool, CanvasBody } from '@server/types/canvas.types'
import type { Canvas as CanvasRow } from '@server/schema/canvases.schema'
import type { ClientRow } from '@/types/row.types'
import type { IconPack } from '@/types/icon.types'

export type CanvasScheme = EncryptionScheme

export type {
  AnnotationLabelPosition,
  AnnotationStrokeCap,
  AnnotationStrokeStyle,
  AnnotationTextBackground,
  AnnotationTool,
  CanvasAnnotation,
  CanvasBody,
  CanvasCamera,
  CanvasCategoryColor,
  CanvasClassMethod,
  CanvasCollectionLayer,
  CanvasColorBy,
  CanvasDataLayer,
  CanvasDataFilter,
  CanvasDataOrigin,
  CanvasDataRender,
  CanvasDataStyle,
  CanvasGroup,
  CanvasLayer,
  CanvasLibraryLayer,
  CanvasMapSettings,
  CanvasPeopleLayer,
  CanvasRouteLayer,
  CanvasSizeBy,
  CanvasStyleLayer,
} from '@server/types/canvas.types'

export {
  ANNOTATION_LABEL_POSITIONS,
  ANNOTATION_STROKE_CAPS,
  ANNOTATION_STROKE_STYLES,
  ANNOTATION_TEXT_BACKGROUNDS,
  CANVAS_CLASS_METHODS,
  CANVAS_MAP_SETTING_KEYS,
} from '@server/types/canvas.types'

/**
 * Everything the toolbar can arm.
 *
 * The eraser is a tool you hold but not a kind of mark: it makes nothing, so
 * it is no part of `AnnotationTool` — nothing keyed by that (what a tool
 * draws, how many clicks it needs, what it can be styled with) has an answer
 * for it.
 */
export type CanvasTool = AnnotationTool | 'erase'

/**
 * A canvas row. `name`, `description`, `icon`, `iconColor` and `body` are read
 * off the row for server-key and decrypted into place for user-e2ee.
 */
export type Canvas = Omit<
  ClientRow<CanvasRow, 'metadataKeyVersion' | 'resharingPolicy'>,
  'name' | 'description'
> & {
  name?: string
  description?: string
  iconPack?: IconPack
  /** The metadata envelope wouldn't open; shown with a placeholder title. */
  undecryptable?: boolean
}

export interface CreateCanvasParams {
  name: string
  description?: string
  icon?: string
  iconColor?: string
  scheme?: CanvasScheme
}
