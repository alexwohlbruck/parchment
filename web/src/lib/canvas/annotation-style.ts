import { markerPaint, type MarkerImageSpec } from '@/lib/map-marker'
import { ANNOTATION_STYLE_DEFAULTS } from '@/lib/canvas/canvas-body'
import {
  type AnnotationLabelPosition,
  type AnnotationTool,
  type CanvasAnnotation,
} from '@/types/canvas.types'
import { type DrawStyle } from '@/lib/canvas/canvas-draw-style'

/**
 * Marks are coloured from the app's palette, like everything else that can
 * be recoloured — see `THEME_COLORS`. A canvas made before that holds a hex,
 * which still works: a colour is resolved on the way to the map, and a CSS
 * value passes straight through.
 */
export const DEFAULT_ANNOTATION_COLOR = 'compass'

/** Where a label sits when nothing has been chosen. */
export const DEFAULT_LABEL_POSITION: AnnotationLabelPosition = 'bottom'

/** What a doodle is drawn at until its stroke width is changed. */
export const DEFAULT_DOODLE_WIDTH = 4

/** Text marks are the words on the map, so they start larger than a label. */
const DEFAULT_TEXT_SIZE: Partial<Record<AnnotationTool, number>> = {
  text: 16,
  note: 13,
}

/**
 * The style properties the paint expressions read, defaults filled in.
 *
 * A dash pattern can't be read from a feature by either engine, so it is
 * carried as a name and matched by a layer per style — see the renderer.
 *
 * Takes anything shaped like a styled mark, so the toolbar can resolve what
 * the *next* mark will look like through the same defaults the map uses.
 */
export function annotationStyle(
  annotation: { tool: AnnotationTool } & DrawStyle,
  resolveColor: (color: string) => string = color => color,
) {
  const color = annotation.color ?? DEFAULT_ANNOTATION_COLOR
  return {
    strokeWidth:
      annotation.strokeWidth ??
      (annotation.tool === 'doodle'
        ? DEFAULT_DOODLE_WIDTH
        : ANNOTATION_STYLE_DEFAULTS.strokeWidth),
    strokeOpacity:
      annotation.strokeOpacity ?? ANNOTATION_STYLE_DEFAULTS.strokeOpacity,
    strokeStyle:
      annotation.strokeStyle ?? ANNOTATION_STYLE_DEFAULTS.strokeStyle,
    strokeCap: annotation.strokeCap ?? ANNOTATION_STYLE_DEFAULTS.strokeCap,
    fillColor: resolveColor(annotation.fillColor ?? color),
    fillOpacity:
      annotation.fillOpacity ?? ANNOTATION_STYLE_DEFAULTS.fillOpacity,
    markerSize: annotation.markerSize ?? ANNOTATION_STYLE_DEFAULTS.markerSize,
    markerShape:
      annotation.markerShape ?? ANNOTATION_STYLE_DEFAULTS.markerShape,
    labelSize:
      annotation.labelSize ??
      DEFAULT_TEXT_SIZE[annotation.tool] ??
      ANNOTATION_STYLE_DEFAULTS.labelSize,
    textBackground: annotation.textBackground ?? 'halo',
  }
}

/** The glyph a pin wears, defaulted. Pins are the only tool with one. */
export function annotationGlyph(annotation: CanvasAnnotation): string {
  return annotation.icon ?? 'MapPin'
}

/**
 * The marker image a pin needs, or null for a `disc`.
 *
 * A disc is drawn as a circle layer with a glyph over it, so it needs only the
 * glyph registered. The other shapes have no circle layer to sit on — their
 * plate is baked into the image — so they need a composed one, keyed by shape,
 * glyph and colours. See `map-marker/marker-image`.
 */
export function annotationMarkerSpec(
  annotation: CanvasAnnotation,
  resolveColor: (color: string) => string,
  isDark: boolean,
): MarkerImageSpec | null {
  const shape = annotation.markerShape ?? ANNOTATION_STYLE_DEFAULTS.markerShape
  if (annotation.tool !== 'pin' || shape === 'disc') return null
  const color = resolveColor(annotation.color ?? DEFAULT_ANNOTATION_COLOR)
  return {
    shape,
    pack: 'lucide',
    name: annotationGlyph(annotation),
    paint: markerPaint(color, shape, isDark),
  }
}

/**
 * The bare glyphs a canvas's pins need registered before they can be drawn.
 *
 * Discs only: the other shapes carry their glyph inside a composed image, and
 * registering the bare one as well would put an image on the map that nothing
 * ever names.
 */
export function annotationIconSpecs(
  annotations: CanvasAnnotation[] | undefined,
): { pack: 'lucide'; name: string }[] {
  return (annotations ?? [])
    .filter(
      annotation =>
        annotation.tool === 'pin' &&
        (annotation.markerShape ?? ANNOTATION_STYLE_DEFAULTS.markerShape) ===
          'disc',
    )
    .map(annotation => ({
      pack: 'lucide' as const,
      name: annotationGlyph(annotation),
    }))
}

/** The composed marker images a canvas's square and glyph pins need. */
export function annotationMarkerSpecs(
  annotations: CanvasAnnotation[] | undefined,
  resolveColor: (color: string) => string,
  isDark: boolean,
): MarkerImageSpec[] {
  return (annotations ?? [])
    .map(annotation => annotationMarkerSpec(annotation, resolveColor, isDark))
    .filter((spec): spec is MarkerImageSpec => spec !== null)
}
