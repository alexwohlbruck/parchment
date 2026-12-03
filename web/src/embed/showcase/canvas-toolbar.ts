/** The canvas drawing toolbar, with a working tool picker. */
import { defineAsyncComponent, h, ref } from 'vue'
import type { CanvasTool } from '@/types/canvas.types'
import type { ShowcaseEntry } from '@/embed/showcase-loader'

const CanvasToolbar = defineAsyncComponent(
  () => import('@/components/library/canvas/CanvasToolbar.vue'),
)

export default {
  render: () => {
    const tool = ref<CanvasTool | null>('line' as CanvasTool)
    return () =>
      h(CanvasToolbar, {
        tool: tool.value,
        canFinish: false,
        canUndo: false,
        vertexCount: 0,
        canUndoEdit: true,
        canRedoEdit: false,
        canRoute: true,
        groups: [],
        groupId: null,
        onArm: (t: CanvasTool | null) => (tool.value = t),
      })
  },
} satisfies ShowcaseEntry
