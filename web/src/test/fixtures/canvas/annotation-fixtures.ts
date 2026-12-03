import type { CanvasAnnotation } from '@/types/canvas.types'

export function annotation(over: Partial<CanvasAnnotation>): CanvasAnnotation {
  return {
    id: 'a',
    tool: 'pin',
    positions: [[0, 0]],
    ...over,
  } as CanvasAnnotation
}
