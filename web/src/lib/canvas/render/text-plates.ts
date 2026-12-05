import { textPlateId, type TextPlateSpec } from '@/lib/canvas/annotation-text'

const RATIO = 2
/** Logical size of the source image; the middle stretches, the corners don't. */
const SIDE = 24
const RADIUS = 6

interface PlateHost {
  hasImage(id: string): boolean
  addImage(
    id: string,
    image: { width: number; height: number; data: Uint8ClampedArray },
    options: {
      pixelRatio: number
      stretchX: [number, number][]
      stretchY: [number, number][]
      content: [number, number, number, number]
    },
  ): unknown
}

function composePlate(spec: TextPlateSpec) {
  const side = SIDE * RATIO
  const canvas = document.createElement('canvas')
  canvas.width = side
  canvas.height = side
  const ctx = canvas.getContext('2d')
  if (!ctx) return null

  const inset = RATIO
  ctx.beginPath()
  ctx.roundRect(inset, inset, side - inset * 2, side - inset * 2, RADIUS * RATIO)
  ctx.fillStyle = spec.fill
  ctx.fill()
  if (spec.border) {
    ctx.lineWidth = RATIO
    ctx.strokeStyle = spec.border
    ctx.globalAlpha = 0.45
    ctx.stroke()
  }
  return {
    width: side,
    height: side,
    data: ctx.getImageData(0, 0, side, side).data,
  }
}

/** Register each plate as a nine-slice image, so a card fits whatever it holds. */
export function ensureTextPlates(
  map: PlateHost | undefined,
  specs: TextPlateSpec[],
) {
  if (!map || typeof map.hasImage !== 'function') return
  const edge = (RADIUS + 1) * RATIO
  const far = SIDE * RATIO - edge
  for (const spec of specs) {
    const id = textPlateId(spec)
    if (map.hasImage(id)) continue
    const image = composePlate(spec)
    if (!image) continue
    map.addImage(id, image, {
      pixelRatio: RATIO,
      stretchX: [[edge, far]],
      stretchY: [[edge, far]],
      content: [edge, edge, far, far],
    })
  }
}
