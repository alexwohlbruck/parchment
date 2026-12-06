import { getCustomColorTint } from '@/lib/color/color-tint'
import { DEFAULT_ANNOTATION_COLOR } from '@/lib/canvas/annotation-style'
import { DEFAULT_NOTE_COLOR, isTextTool } from '@/lib/canvas/annotation-tools'
import type { CanvasAnnotation } from '@/types/canvas.types'

/** The card behind a note or a plated text mark, as a stretchable map image. */
export interface TextPlateSpec {
  fill: string
  border: string | null
}

export interface TextPaint {
  textColor: string
  haloColor: string
  haloWidth: number
  plate: TextPlateSpec | null
}

const INK = { day: '#1f2937', night: '#f9fafb' } as const
const HALO = { day: '#ffffff', night: '#0b1220' } as const

export function textPlateId(spec: TextPlateSpec): string {
  return `canvas-plate-${spec.fill}-${spec.border ?? 'none'}`.replace(/#/g, '')
}

/**
 * How a text mark or note is painted.
 *
 * A text mark keeps its colour readable against the map with a halo, or sits
 * on a plate tinted from it. A note is always a light card, whatever the
 * map's lighting, because that is what a sticky note looks like.
 */
export function annotationTextPaint(
  annotation: CanvasAnnotation,
  resolveColor: (color: string) => string = color => color,
  isDark = false,
): TextPaint {
  const fallback = annotation.tool === 'note' ? DEFAULT_NOTE_COLOR : DEFAULT_ANNOTATION_COLOR
  const color = resolveColor(annotation.color ?? fallback)
  const light = isDark ? 'night' : 'day'

  if (annotation.tool === 'note') {
    const tint = getCustomColorTint(color, 'solid', false)
    return {
      textColor: tint?.foreground ?? INK.day,
      haloColor: HALO.day,
      haloWidth: 0,
      plate: { fill: tint?.background ?? '#fef9c3', border: tint?.ring ?? null },
    }
  }

  const background = annotation.textBackground ?? 'halo'
  if (background === 'plate') {
    const tint = getCustomColorTint(color, 'solid', isDark)
    return {
      textColor: tint?.foreground ?? INK[light],
      haloColor: HALO[light],
      haloWidth: 0,
      plate: { fill: tint?.background ?? HALO[light], border: null },
    }
  }

  const ghost = getCustomColorTint(color, 'ghost', isDark)
  return {
    textColor: ghost?.foreground ?? color,
    haloColor: HALO[light],
    haloWidth: background === 'halo' ? 1.6 : 0,
    plate: null,
  }
}

/** The plates a run of marks needs registered before its layers draw. */
export function annotationPlateSpecs(
  annotations: CanvasAnnotation[],
  resolveColor: (color: string) => string,
  isDark: boolean,
): TextPlateSpec[] {
  const specs = new Map<string, TextPlateSpec>()
  for (const annotation of annotations) {
    if (!isTextTool(annotation.tool)) continue
    const { plate } = annotationTextPaint(annotation, resolveColor, isDark)
    if (plate) specs.set(textPlateId(plate), plate)
  }
  return [...specs.values()]
}
