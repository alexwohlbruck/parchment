<script setup lang="ts">
/**
 * The drawing tools, floating over the map for as long as a canvas is open.
 *
 * Always available, never behind a menu: annotating is the thing you do most
 * on a canvas, and a tool you have to go and find is a tool you don't use. It
 * mirrors the shape of Felt's toolbar — a tool strip with the open-ended
 * shapes offering Done and Undo once you're mid-draw.
 *
 * What the armed tool can be *set* to comes in through the `options` slot —
 * see `CanvasToolOptions` — and sits under a divider in the same box, so the
 * two read as one control rather than two things floating over the map.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Button } from '@/components/ui/button'
import { Separator } from '@/components/ui/separator'
import ResponsiveDropdown from '@/components/responsive/ResponsiveDropdown.vue'
import {
  CheckIcon,
  CircleIcon,
  EraserIcon,
  FolderIcon,
  FolderOpenIcon,
  LayersIcon,
  MapPinIcon,
  MinusIcon,
  MousePointer2Icon,
  PencilIcon,
  PentagonIcon,
  RedoIcon,
  SquareIcon,
  StickyNoteIcon,
  TypeIcon,
  TimerIcon,
  UndoIcon,
  WaypointsIcon,
} from 'lucide-vue-next'
import type { CanvasTool } from '@/types/canvas.types'
import { TOOL_STYLE_OPTIONS } from '@/lib/canvas/canvas-draw-style'

const props = defineProps<{
  tool: CanvasTool | null
  canFinish: boolean
  canUndo: boolean
  vertexCount: number
  /** Whether the canvas itself has anything to step back to, or forward to. */
  canUndoEdit: boolean
  canRedoEdit: boolean
  /** False when nothing is configured that can plan a route. */
  canRoute: boolean
  /** The canvas's groups, flattened, for the destination picker. */
  groups: { id: string; name: string; depth: number }[]
  /** Which of them new marks are filed in. Null is the canvas itself. */
  groupId: string | null
}>()

const emit = defineEmits<{
  arm: [tool: CanvasTool | null]
  'update:groupId': [id: string | null]
  finish: []
  undo: []
  undoEdit: []
  redoEdit: []
}>()

const { t } = useI18n()

/**
 * Each tool's glyph and its single-key shortcut, Felt-style. A hint carries
 * what the tool can do beyond clicking — held keys and the like — where it
 * can be found without taking up room on the bar.
 */
type ToolItem = {
  id: CanvasTool
  icon: typeof MapPinIcon
  key: string
  hint?: string
}

const DRAW_TOOLS: ToolItem[] = [
  { id: 'pin', icon: MapPinIcon, key: 'P' },
  { id: 'line', icon: MinusIcon, key: 'L', hint: 'straight' },
  { id: 'route', icon: WaypointsIcon, key: 'R' },
  { id: 'polygon', icon: PentagonIcon, key: 'O', hint: 'close' },
  { id: 'rectangle', icon: SquareIcon, key: 'E', hint: 'square' },
  { id: 'circle', icon: CircleIcon, key: 'I', hint: 'radius' },
  { id: 'isochrone', icon: TimerIcon, key: 'T', hint: 'isochrone' },
  { id: 'doodle', icon: PencilIcon, key: 'D', hint: 'doodle' },
]

// Their own unit, so a phone wraps them onto the second row with the edit
// actions rather than clipping the end of the shape tools.
const WORD_TOOLS: ToolItem[] = [
  { id: 'text', icon: TypeIcon, key: 'A', hint: 'text' },
  { id: 'note', icon: StickyNoteIcon, key: 'N', hint: 'note' },
]

// With the edit actions, not the draw tools: erase takes marks away, like
// undo, and keeping it there means the phone-width wrap (draw tools on one
// row, everything that acts on what's drawn below them) is a real grouping.
const ERASE_TOOL: ToolItem = {
  id: 'erase',
  icon: EraserIcon,
  key: 'X',
  hint: 'erase',
}

function isDisabled(item: ToolItem) {
  // Both lean on the routing engine; neither works without one.
  return (item.id === 'route' || item.id === 'isochrone') && !props.canRoute
}

function toolTitle(item: ToolItem) {
  const name = `${t(`canvases.toolbar.tools.${item.id}`)} (${item.key})`
  if (isDisabled(item)) return t('canvases.toolbar.hints.routingUnavailable')
  return item.hint
    ? `${name} · ${t(`canvases.toolbar.hints.${item.hint}`)}`
    : name
}

/**
 * Nine buttons at 32px overflow a narrow phone, and the box is clipped, so the
 * end tools would simply be lost. The strip steps down a size instead — the
 * grouping survives, and every tool stays reachable.
 */
const TOOL_BUTTON = 'size-7 min-[380px]:size-8'
const TOOL_ICON = 'size-3.5 min-[380px]:size-4'

/** Mid-draw only for the shapes that don't finish themselves. */
const isDrawing = computed(() => props.vertexCount > 0)

/**
 * One button, two meanings: the last point while a shape is being drawn, the
 * last thing done otherwise. Both land on the same history in the editor, so
 * this is about what the button says rather than what it does.
 */
function undo() {
  if (isDrawing.value) emit('undo')
  else emit('undoEdit')
}

const activeGroup = computed(() =>
  props.groups.find(group => group.id === props.groupId),
)

/**
 * The destination, named on the toolbar rather than only in the panel: you
 * draw with your eyes on the map, and a pin that quietly files itself
 * somewhere you can't see is how a canvas gets untidy.
 */
const destinationItems = computed(() => [
  { type: 'label' as const, label: t('canvases.groups.destination') },
  {
    type: 'item' as const,
    id: 'canvas',
    label: t('canvases.groups.canvas'),
    icon: LayersIcon,
    active: !activeGroup.value,
    onSelect: () => emit('update:groupId', null),
  },
  ...props.groups.map(group => ({
    type: 'item' as const,
    id: group.id,
    // Nesting reads as indentation; the menu has no depth of its own.
    label: '\u2003'.repeat(group.depth) + group.name,
    icon: FolderIcon,
    active: group.id === props.groupId,
    onSelect: () => emit('update:groupId', group.id),
  })),
])
</script>

<template>
  <div
    class="pointer-events-auto rounded-xl border bg-background/95 backdrop-blur-sm shadow-lg overflow-hidden"
  >
    <!-- Wraps rather than overflows: the box is rounded and clipped, so a
         strip too wide for a phone would lose its last buttons entirely.
         Each inner div is a unit that can't break, so the wrap always lands
         between the draw tools and the edit actions — the same split on
         every phone, never mid-tools wherever the width happens to run out. -->
    <div class="flex flex-wrap justify-center items-center gap-0.5 p-1">
      <div class="flex items-center gap-0.5">
        <Button
          variant="ghost"
          size="icon"
          :class="[TOOL_BUTTON, !tool && 'bg-secondary text-foreground']"
          :title="t('canvases.toolbar.select')"
          :aria-label="t('canvases.toolbar.select')"
          @click="emit('arm', null)"
        >
          <MousePointer2Icon :class="TOOL_ICON" />
        </Button>

        <Separator orientation="vertical" class="h-5 mx-0.5" />

        <Button
          v-for="item in DRAW_TOOLS"
          :key="item.id"
          variant="ghost"
          size="icon"
          :class="[TOOL_BUTTON, tool === item.id && 'bg-secondary text-foreground']"
          :disabled="isDisabled(item)"
          :title="toolTitle(item)"
          :aria-label="t(`canvases.toolbar.tools.${item.id}`)"
          @click="emit('arm', item.id)"
        >
          <component :is="item.icon" :class="TOOL_ICON" />
        </Button>
      </div>

      <div class="flex items-center gap-0.5">
        <Separator orientation="vertical" class="hidden sm:block h-5 mx-0.5" />
        <Button
          v-for="item in WORD_TOOLS"
          :key="item.id"
          variant="ghost"
          size="icon"
          :class="[TOOL_BUTTON, tool === item.id && 'bg-secondary text-foreground']"
          :title="toolTitle(item)"
          :aria-label="t(`canvases.toolbar.tools.${item.id}`)"
          @click="emit('arm', item.id)"
        >
          <component :is="item.icon" :class="TOOL_ICON" />
        </Button>

        <!-- The boundary divider only makes sense while both units share a
             row; on a wrapped row it would dangle at the front. -->
        <Separator orientation="vertical" class="h-5 mx-0.5" />

        <Button
          variant="ghost"
          size="icon"
          :class="[
            TOOL_BUTTON,
            tool === ERASE_TOOL.id && 'bg-secondary text-foreground',
          ]"
          :title="toolTitle(ERASE_TOOL)"
          :aria-label="t(`canvases.toolbar.tools.${ERASE_TOOL.id}`)"
          @click="emit('arm', ERASE_TOOL.id)"
        >
          <EraserIcon :class="TOOL_ICON" />
        </Button>

        <!-- Where the next mark gets filed. Only worth showing once there is
             somewhere else for it to go. -->
        <template v-if="groups.length && !isDrawing">
          <Separator orientation="vertical" class="h-5 mx-0.5" />
          <ResponsiveDropdown
            :items="destinationItems"
            align="end"
            :title="t('canvases.groups.destination')"
          >
            <template #trigger>
              <Button
                variant="ghost"
                size="sm"
                class="h-7 min-[380px]:h-8 gap-1.5 px-2 max-w-36"
                :class="activeGroup && 'text-primary'"
                :title="t('canvases.groups.destination')"
              >
                <component
                  :is="activeGroup ? FolderOpenIcon : LayersIcon"
                  :class="[TOOL_ICON, 'shrink-0']"
                />
                <!-- The bar is already tight on a phone; there the icon and
                     its colour carry it, and the menu names the destination. -->
                <span class="text-xs truncate hidden sm:inline">
                  {{ activeGroup?.name ?? t('canvases.groups.canvas') }}
                </span>
              </Button>
            </template>
          </ResponsiveDropdown>
        </template>

        <!-- The trailing pair never changes shape, whatever the state.
             The bar is centred over the map, so a button that comes and goes
             re-centres the whole thing — which reads as flicker while you are
             mid-shape and clicking. Undo is always undo; the second slot is
             Redo until there is a shape to finish, and Done while there is. -->
        <Separator orientation="vertical" class="h-5 mx-0.5" />
        <Button
          variant="ghost"
          size="icon"
          :class="TOOL_BUTTON"
          :disabled="isDrawing ? !canUndo : !canUndoEdit"
          :title="`${t('canvases.toolbar.undoEdit')} (⌘Z)`"
          :aria-label="t('canvases.toolbar.undoEdit')"
          @click="undo"
        >
          <UndoIcon :class="TOOL_ICON" />
        </Button>

        <!-- Finishing is the only thing worth offering mid-shape, and it takes
             the redo slot rather than a place of its own. -->
        <Button
          v-if="isDrawing"
          variant="ghost"
          size="icon"
          :class="[TOOL_BUTTON, 'text-primary hover:text-primary']"
          :disabled="!canFinish"
          :title="`${t('general.done')} (⏎)`"
          :aria-label="t('general.done')"
          @click="emit('finish')"
        >
          <CheckIcon :class="TOOL_ICON" />
        </Button>
        <Button
          v-else
          variant="ghost"
          size="icon"
          :class="TOOL_BUTTON"
          :disabled="!canRedoEdit"
          :title="`${t('canvases.toolbar.redoEdit')} (⌘⇧Z)`"
          :aria-label="t('canvases.toolbar.redoEdit')"
          @click="emit('redoEdit')"
        >
          <RedoIcon :class="TOOL_ICON" />
        </Button>
      </div>
    </div>

    <!-- What the armed tool is set to: the same box, under a divider, so
         the two read as one control rather than two things floating over
         the map. -->
    <div
      v-if="tool && TOOL_STYLE_OPTIONS[tool].length"
      class="border-t p-1 flex flex-wrap justify-center items-center gap-0.5"
    >
      <slot name="options" />
    </div>
    <div v-if="$slots.placement" class="border-t p-1">
      <slot name="placement" />
    </div>
  </div>
</template>
