<script setup lang="ts">
/**
 * Everything you can do to a canvas as a whole, from the header of the canvas
 * you have open — the counterpart to the collection menu on a collection.
 *
 * Its map appearance lives here too rather than in a control of its own. The
 * switches are set once while a canvas is being composed and never touched
 * again, so they belong behind the same overflow the rename and the delete
 * are behind, not taking up header width beside them.
 */
import { computed, markRaw } from 'vue'
import { useI18n } from 'vue-i18n'
import ResponsiveDropdown from '@/components/responsive/ResponsiveDropdown.vue'
import type { MenuItemDefinition } from '@/components/responsive/menu.types'
import { Button } from '@/components/ui/button'
import { Switch } from '@/components/ui/switch'
import { useAppService } from '@/services/app.service'
import { toast } from '@/lib/toast'
import { useCanvasesService } from '@/services/library/canvases.service'
import { currentMapSettings } from '@/composables/canvas/useCanvasMapSettings'
import { canvasCollection } from '@/lib/canvas/canvas-geo'
import { exportGeoFile } from '@/lib/geo-file/geo-write'
import type { GeoFormat } from '@/lib/geo-file/geo-format'
import { geoExportItems } from '@/components/geo-file/geo-export-items'
import { themeColorToHex } from '@/lib/color/theme-color'
import {
  ArchiveIcon,
  ArchiveRestoreIcon,
  DownloadIcon,
  Building2Icon,
  DoorOpenIcon,
  InfoIcon,
  MapPinIcon,
  MoreVerticalIcon,
  MountainSnowIcon,
  PencilIcon,
  RouteIcon,
  ScanIcon,
  ScanLineIcon,
  SignpostIcon,
  SlidersHorizontalIcon,
  TrainFrontIcon,
  Trash2Icon,
} from 'lucide-vue-next'
import { emptyCanvasBody } from '@/lib/canvas/canvas-body'
import { type Canvas, type CanvasBody, type CanvasMapSettings } from '@/types/canvas.types'

const props = defineProps<{
  canvas: Canvas
  /** Absent means the canvas follows whatever the app is set to. */
  mapSettings?: CanvasMapSettings
  /** The editor's working copy, which can be ahead of the saved one. */
  body?: CanvasBody
  /** Whether the canvas opens on a view its author saved. */
  hasStartView?: boolean
}>()

const emit = defineEmits<{
  'update:mapSettings': [value: CanvasMapSettings | undefined]
  /** True saves the view on screen as where the canvas opens; false clears it. */
  setStartView: [set: boolean]
  edit: []
  deleted: []
}>()

const { t } = useI18n()
const appService = useAppService()
const canvasesService = useCanvasesService()

const ROWS: {
  key: keyof CanvasMapSettings
  icon: typeof Building2Icon
  label: string
}[] = [
  { key: 'objects3d', icon: Building2Icon, label: '3dObjects' },
  { key: 'terrain3d', icon: MountainSnowIcon, label: '3dTerrain' },
  { key: 'hdRoads', icon: RouteIcon, label: 'hdRoads' },
  { key: 'indoorMaps', icon: DoorOpenIcon, label: 'indoorMaps' },
  { key: 'poiLabels', icon: InfoIcon, label: 'poiLabels' },
  { key: 'roadLabels', icon: SignpostIcon, label: 'roadLabels' },
  { key: 'transitLabels', icon: TrainFrontIcon, label: 'transitLabels' },
  { key: 'placeLabels', icon: MapPinIcon, label: 'placeLabels' },
]

const overriding = computed(() => !!props.mapSettings)

/** Off, the switches report what the app is set to rather than going blank. */
function valueOf(key: keyof CanvasMapSettings) {
  return (props.mapSettings ?? currentMapSettings())[key]
}

function setOverriding(on: boolean) {
  emit('update:mapSettings', on ? currentMapSettings() : undefined)
}

function set(key: keyof CanvasMapSettings, value: boolean) {
  if (!props.mapSettings) return
  emit('update:mapSettings', { ...props.mapSettings, [key]: value })
}

function exportFile(format: GeoFormat) {
  const body = props.body ?? props.canvas.body ?? emptyCanvasBody()
  exportGeoFile(
    canvasCollection(body, themeColorToHex),
    canvasesService.displayName(props.canvas),
    format,
  )
}

async function remove() {
  const confirmed = await appService.confirm({
    title: t('canvases.delete.title'),
    description: t('canvases.delete.description', {
      name: canvasesService.displayName(props.canvas),
    }),
    continueText: t('general.delete'),
    cancelText: t('general.cancel'),
    destructive: true,
  })
  if (!confirmed) return
  if (await canvasesService.deleteCanvas(props.canvas.id)) emit('deleted')
}

/**
 * The appearance rows keep the menu open — a canvas's look is judged against
 * the map behind it, and closing after every switch would mean reopening the
 * menu eight times to dress one canvas.
 */
const appearanceItems = computed<MenuItemDefinition[]>(() => [
  {
    type: 'item',
    id: 'override',
    label: t('canvases.mapSettings.override'),
    keepOpen: true,
    trailing: markRaw(Switch),
    trailingProps: {
      modelValue: overriding.value,
      'onUpdate:modelValue': setOverriding,
    },
    onSelect: () => setOverriding(!overriding.value),
  },
  { type: 'separator' },
  // Shown while the canvas has no set of its own, so you can see what it
  // would take over, but not movable until it does.
  ...ROWS.map(row => ({
    type: 'item' as const,
    id: row.key,
    label: t(`settings.mapSettings.configuration.${row.label}`),
    icon: markRaw(row.icon),
    disabled: !overriding.value,
    keepOpen: true,
    trailing: markRaw(Switch),
    trailingProps: {
      modelValue: valueOf(row.key),
      disabled: !overriding.value,
      'onUpdate:modelValue': (value: boolean) => set(row.key, value),
    },
    onSelect: () => set(row.key, !valueOf(row.key)),
  })),
])

const menuItems = computed<MenuItemDefinition[]>(() => [
  {
    type: 'submenu',
    id: 'appearance',
    label: t('canvases.mapSettings.title'),
    icon: markRaw(SlidersHorizontalIcon),
    active: overriding.value,
    items: appearanceItems.value,
  },
  {
    type: 'item',
    id: 'start-view',
    label: t('canvases.view.set'),
    icon: markRaw(ScanIcon),
    onSelect: () => {
      emit('setStartView', true)
      toast.success(t('canvases.view.saved'))
    },
  },
  ...(props.hasStartView
    ? [
        {
          type: 'item' as const,
          id: 'clear-start-view',
          label: t('canvases.view.clear'),
          icon: markRaw(ScanLineIcon),
          onSelect: () => {
            emit('setStartView', false)
            toast.success(t('canvases.view.cleared'))
          },
        },
      ]
    : []),
  { type: 'separator' },
  {
    type: 'item',
    id: 'edit',
    label: t('canvases.dialog.editTitle'),
    icon: markRaw(PencilIcon),
    onSelect: () => emit('edit'),
  },
  {
    type: 'submenu',
    id: 'export',
    label: t('geoFile.export'),
    icon: markRaw(DownloadIcon),
    items: geoExportItems(t, exportFile),
  },
  {
    type: 'item',
    id: 'archive',
    label: t(props.canvas.archivedAt ? 'general.unarchive' : 'general.archive'),
    icon: markRaw(props.canvas.archivedAt ? ArchiveRestoreIcon : ArchiveIcon),
    onSelect: () => canvasesService.setArchived(props.canvas.id, !props.canvas.archivedAt),
  },
  {
    type: 'item',
    id: 'delete',
    label: t('general.delete'),
    icon: markRaw(Trash2Icon),
    variant: 'destructive',
    onSelect: remove,
  },
])
</script>

<template>
  <ResponsiveDropdown align="end" :items="menuItems">
    <template #trigger="{ open }">
      <Button variant="ghost" size="icon" :aria-label="t('general.more')" class="size-8" @click.stop="open">
        <MoreVerticalIcon class="size-4" />
      </Button>
    </template>
  </ResponsiveDropdown>
</template>
