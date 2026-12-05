<script setup lang="ts">
/**
 * One annotation in the canvas panel, expanding into its own properties.
 *
 * Marks are made fast and named later — often much later — so everything
 * about one stays editable: what it's called, what colour it is, and for a
 * pin, the glyph inside it. Editing happens in place rather than in a dialog,
 * because you are looking at the map while you do it.
 */
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { useInlineRename } from '@/composables/library/useInlineRename'
import { useResponsive } from '@/composables/useResponsive'
import { Switch } from '@/components/ui/switch'
import { IconPicker } from '@/components/ui/icon-picker'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import CanvasAnnotationStyle from './CanvasAnnotationStyle.vue'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import {
  ChevronRightIcon,
  CircleIcon,
  CrosshairIcon,
  GripVerticalIcon,
  MapPinIcon,
  MinusIcon,
  MoreHorizontalIcon,
  PencilIcon,
  PentagonIcon,
  SquareIcon,
  StickyNoteIcon,
  TimerIcon,
  Trash2Icon,
  TypeIcon,
  WaypointsIcon,
} from 'lucide-vue-next'
import { Textarea } from '@/components/ui/textarea'
import { isTextTool } from '@/lib/canvas/annotation-tools'
import {
  annotationMeasurement,
  annotationMetrics,
} from '@/lib/canvas/annotation-metrics'
import {
  DEFAULT_ANNOTATION_COLOR,
  DEFAULT_LABEL_POSITION,
} from '@/lib/canvas/annotation-style'
import { themeColorToHex } from '@/lib/color/theme-color'
import {
  ANNOTATION_LABEL_POSITIONS,
  type AnnotationLabelPosition,
  type AnnotationTool,
  type CanvasAnnotation,
} from '@/types/canvas.types'
import { useMeasureUnits } from '@/composables/map/useMeasureUnits'

const props = defineProps<{
  annotation: CanvasAnnotation
  /** An open mark is the selected one; there is no third state to draw. */
  expanded?: boolean
  /** Just drawn, so its name is the next thing to type. */
  fresh?: boolean
}>()

const emit = defineEmits<{
  update: [patch: Partial<CanvasAnnotation>]
  remove: []
  toggleExpanded: []
  zoomTo: []
}>()

const { t } = useI18n()

const TOOL_ICONS: Record<AnnotationTool, typeof MapPinIcon> = {
  pin: MapPinIcon,
  line: MinusIcon,
  route: WaypointsIcon,
  polygon: PentagonIcon,
  rectangle: SquareIcon,
  circle: CircleIcon,
  isochrone: TimerIcon,
  doodle: PencilIcon,
  text: TypeIcon,
  note: StickyNoteIcon,
}

/** For text and notes the label is the mark itself, so it is edited as text. */
const isText = computed(() => isTextTool(props.annotation.tool))

const color = computed(
  () => props.annotation.color ?? DEFAULT_ANNOTATION_COLOR,
)
/** The swatch has to paint a real colour, not the name of one. */
const swatch = computed(() => themeColorToHex(color.value))

const labelPosition = computed(
  () => props.annotation.labelPosition ?? DEFAULT_LABEL_POSITION,
)

const labelPositions = computed(() =>
  ANNOTATION_LABEL_POSITIONS.map(position => ({
    value: position,
    label: t(`canvases.annotations.positions.${position}`),
  })),
)

const { formatDistance, formatArea } = useMeasureUnits(
  computed(() => !!props.expanded),
)

/**
 * How long or how large the mark is. A drawn shape almost always has a
 * question behind it — how far is that, how big is this — and the answer is
 * already implied by the geometry.
 */
function formatMetric(metric: { kind: 'length' | 'area'; value: number }) {
  return metric.kind === 'area'
    ? formatArea(metric.value)
    : formatDistance(metric.value)
}

/** The headline number, for the collapsed row where there is room for one. */
const measurement = computed(() => {
  const measure = annotationMeasurement(props.annotation)
  return measure ? formatMetric(measure) : null
})

/** Everything the measure tool could say about it, for the open row. */
const metrics = computed(() =>
  annotationMetrics(props.annotation)
    .map(metric => ({
      key: metric.key,
      label: t(`canvases.annotations.metrics.${metric.key}`),
      value: formatMetric(metric),
    }))
    .filter(metric => metric.value),
)

const label = ref(props.annotation.label ?? '')
const labelInput = ref<InstanceType<typeof Input> | null>(null)

const { isMobileScreen } = useResponsive()

/**
 * A mark that has just been made is almost always about to be named, so the
 * field takes focus the moment its row opens — the same reflex Felt has when
 * it drops a pin. Selecting existing text means a rename is one keystroke.
 *
 * Not on a phone, though: there the focus rides in with the keyboard and
 * drags the bottom sheet open over the map after every single mark, which
 * turns a run of pins into a fight with the sheet. Drawing is the activity;
 * naming waits for a tap on the field.
 */
const root = ref<HTMLElement | null>(null)

watch(
  () => props.expanded,
  async expanded => {
    if (!expanded) return
    label.value = props.annotation.label ?? ''
    await nextTick()
    // Selected on the map, the row may be anywhere down the list.
    root.value?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
    // Only a mark just drawn: one picked on the map keeps the keyboard, so
    // Delete and Escape still act on it.
    if (!props.fresh || isMobileScreen.value || isText.value) return
    const el = (labelInput.value?.$el ?? labelInput.value) as
      | HTMLInputElement
      | undefined
    el?.focus?.()
    el?.select?.()
  },
  { immediate: true },
)

// Text typed on the map lands here too.
watch(
  () => props.annotation.label,
  next => (label.value = next ?? ''),
)

function commitLabel() {
  const next = label.value.trim()
  if (next !== (props.annotation.label ?? '')) {
    emit('update', { label: next || undefined })
  }
}

const fallbackName = computed(() =>
  t(`canvases.toolbar.tools.${props.annotation.tool}`),
)

/**
 * A mark's name is its label, so renaming it from the list is the same edit
 * as typing one in its properties — and clicking the title is the quickest
 * way to it without opening the row at all.
 */
const {
  renaming,
  draft,
  input: renameField,
  start: startRename,
  commit: commitRename,
  cancel: cancelRename,
  onMenuClose,
} = useInlineRename({
  value: () => props.annotation.label || fallbackName.value,
  onCommit: name => emit('update', { label: name }),
})
</script>

<template>
  <div
    ref="root"
    class="rounded-lg border bg-card overflow-hidden transition-colors"
    :class="expanded && 'border-primary bg-primary/5'"
  >
    <div class="flex items-center gap-2 px-2 py-1.5">
      <GripVerticalIcon
        class="size-3.5 shrink-0 text-muted-foreground/60 cursor-grab canvas-stack-handle"
      />
      <button
        class="flex items-center gap-2 min-w-0 flex-1 text-left"
        :aria-expanded="expanded"
        @click="emit('toggleExpanded')"
      >
        <ChevronRightIcon
          class="size-3 shrink-0 text-muted-foreground transition-transform duration-150"
          :class="expanded && 'rotate-90'"
        />
        <span
          class="size-4 shrink-0 rounded-full flex items-center justify-center"
          :style="{ background: swatch }"
        >
          <component
            :is="TOOL_ICONS[annotation.tool]"
            class="size-2.5 text-white"
          />
        </span>
        <span class="min-w-0 flex-1">
          <Input
            v-if="renaming"
            ref="renameField"
            v-model="draft"
            class="h-6 text-sm"
            @click.stop
            @blur="commitRename"
            @keydown.enter="commitRename"
            @keydown.esc="cancelRename"
          />
          <!-- The name is the way in to renaming it, and only the name: the
               box hugs the text, so the rest of the row still opens the
               mark's properties. -->
          <span
            v-else
            class="inline-block max-w-full align-top text-sm truncate cursor-text hover:underline decoration-dotted underline-offset-2"
            :title="t('canvases.annotations.rename')"
            @click.stop="startRename"
          >
            {{ annotation.label || fallbackName }}
          </span>
          <!-- What the mark is, and how big — the question behind drawing it. -->
          <span
            v-if="annotation.routed || measurement"
            class="block text-[11px] text-muted-foreground truncate"
          >
            <template v-if="annotation.routed">
              {{ t(`directions.modes.${annotation.routed.mode}`) }}
            </template>
            <template v-if="annotation.routed && measurement"> · </template>
            <template v-if="measurement">{{ measurement }}</template>
          </span>
        </span>
      </button>

      <Button
        variant="ghost"
        size="icon"
        class="size-7 shrink-0"
        :title="t('canvases.annotations.zoomTo')"
        :aria-label="t('canvases.annotations.zoomTo')"
        @click="emit('zoomTo')"
      >
        <CrosshairIcon class="size-3.5" />
      </Button>
      <!-- Deleting sits behind the same overflow menu a layer row uses:
           the two lists read as one thing, and neither loses a mark to a
           mis-tap. -->
      <DropdownMenu>
        <DropdownMenuTrigger as-child>
          <Button variant="ghost" size="icon" :aria-label="t('general.more')" class="size-7 shrink-0">
            <MoreHorizontalIcon class="size-3.5" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end" @close-auto-focus="onMenuClose">
          <DropdownMenuItem @click="startRename">
            <PencilIcon class="size-3.5" />
            {{ t('canvases.annotations.rename') }}
          </DropdownMenuItem>
          <DropdownMenuItem class="text-destructive" @click="emit('remove')">
            <Trash2Icon class="size-3.5" />
            {{ t('canvases.annotations.remove') }}
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
    </div>

    <!-- Properties read down the left and are set down the right, the way
         every other inspector in the app does. -->
    <div v-if="expanded" class="border-t px-3 py-1.5">
      <div v-if="isText" class="py-1.5 space-y-1.5">
        <span class="text-xs">{{ t('canvases.annotations.text') }}</span>
        <Textarea
          v-model="label"
          class="min-h-14 text-xs resize-none"
          :placeholder="
            t(
              annotation.tool === 'note'
                ? 'canvases.annotations.notePlaceholder'
                : 'canvases.annotations.textPlaceholder',
            )
          "
          @blur="commitLabel"
        />
      </div>
      <div v-else class="flex items-center justify-between gap-3 py-1.5 min-h-7">
        <span class="text-xs shrink-0">
          {{ t('canvases.annotations.name') }}
        </span>
        <Input
          ref="labelInput"
          v-model="label"
          class="h-7 w-40 text-xs"
          :placeholder="t('canvases.annotations.labelPlaceholder')"
          @blur="commitLabel"
          @keydown.enter="commitLabel"
        />
      </div>

      <!-- What the shape measures, the way the measure tool would put it. -->
      <div
        v-for="metric in metrics"
        :key="metric.key"
        class="flex items-center justify-between gap-3 py-1.5 min-h-7"
      >
        <span class="text-xs shrink-0 text-muted-foreground">
          {{ metric.label }}
        </span>
        <span class="text-xs tabular-nums">{{ metric.value }}</span>
      </div>

      <div class="flex items-center justify-between gap-3 py-1.5 min-h-7">
        <span class="text-xs shrink-0">
          {{ t('canvases.annotations.color') }}
        </span>
        <IconPicker
          compact
          color-only
          allow-custom-color
          :model-value="{
            icon: '',
            color: annotation.color ?? DEFAULT_ANNOTATION_COLOR,
          }"
          @update:model-value="v => emit('update', { color: v.color })"
        />
      </div>

      <!-- Only a pin has room for a glyph; the rest are outlines. -->
      <div
        v-if="annotation.tool === 'pin'"
        class="flex items-center justify-between gap-3 py-1.5 min-h-7"
      >
        <span class="text-xs shrink-0">
          {{ t('canvases.annotations.icon') }}
        </span>
        <IconPicker
          compact
          :model-value="{
            icon: annotation.icon ?? 'MapPin',
            color: 'cobalt',
          }"
          @update:model-value="v => emit('update', { icon: v.icon })"
        />
      </div>

      <CanvasAnnotationStyle
        :annotation="annotation"
        @update="patch => emit('update', patch)"
      />

      <!-- Naming a mark and printing that name on the map are different
           decisions, so where it goes only appears once it goes anywhere. -->
      <div
        v-if="annotation.label && !isText"
        class="flex items-center justify-between gap-3 py-1.5 min-h-7"
      >
        <span class="text-xs shrink-0">
          {{ t('canvases.annotations.showLabel') }}
        </span>
        <Switch
          :model-value="annotation.labelVisible !== false"
          @update:model-value="v => emit('update', { labelVisible: v })"
        />
      </div>

      <div
        v-if="annotation.label && annotation.labelVisible !== false && !isText"
        class="flex items-center justify-between gap-3 py-1.5 min-h-7"
      >
        <span class="text-xs shrink-0">
          {{ t('canvases.annotations.labelPosition') }}
        </span>
        <Select
          :model-value="labelPosition"
          @update:model-value="
            v => emit('update', { labelPosition: v as AnnotationLabelPosition })
          "
        >
          <SelectTrigger class="h-7 w-36 text-xs">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem
              v-for="position in labelPositions"
              :key="position.value"
              :value="position.value"
              class="text-xs"
            >
              {{ position.label }}
            </SelectItem>
          </SelectContent>
        </Select>
      </div>
    </div>
  </div>
</template>
