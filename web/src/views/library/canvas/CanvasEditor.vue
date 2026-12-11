<script setup lang="ts">
/**
 * A canvas, open for editing, in the sheet beside the map.
 *
 * The canvas's layers render on the map for as long as this view is mounted,
 * whether or not the canvas is switched on in the library — you are looking
 * at the thing you are arranging. Changes are held locally and written on
 * Save; leaving with unsaved work asks first, which is also what the sheet's
 * close button ends up doing.
 */
import {
  computed,
  nextTick,
  onScopeDispose,
  provide,
  ref,
  shallowRef,
  watch,
} from 'vue'
import { useHotkeys } from '@/composables/useHotkeys'
import { useUndoScope } from '@/composables/useUndoScope'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { storeToRefs } from 'pinia'
import { AppRoute } from '@/router/app-route'
import { useCanvasesStore } from '@/stores/library/canvases.store'
import { useSyncStore } from '@/stores/sync.store'
import { useCanvasesService } from '@/services/library/canvases.service'
import { useCollectionsService } from '@/services/library/collections.service'
import { useCanvasRendering } from '@/composables/canvas/useCanvasRendering'
import { useCanvasAnnotations } from '@/composables/canvas/useCanvasAnnotations'
import MapCrosshair from '@/components/map/placement/MapCrosshair.vue'
import type { CrosshairAction } from '@/lib/canvas/annotation-tools'
import { useCanvasDrawStyle } from '@/composables/canvas/useCanvasDrawStyle'
import { useAnnotationEditing } from '@/composables/canvas/useAnnotationEditing'
import { useCanvasHistory } from '@/composables/canvas/useCanvasHistory'
import { useCanvasMapSettings } from '@/composables/canvas/useCanvasMapSettings'
import {
  useMapPoiClickSuppression,
} from '@/composables/map/useMapPoiClickSuppression'
import type { CanvasMapSettings } from '@/types/canvas.types'
import CanvasContextMenu from '@/components/library/canvas/CanvasContextMenu.vue'
import CanvasFeaturePopup from '@/components/library/canvas/CanvasFeaturePopup.vue'
import CanvasTextEditor from '@/components/library/canvas/CanvasTextEditor.vue'
import CanvasAttributeTable from '@/components/library/canvas/CanvasAttributeTable.vue'
import { featureAnchor } from '@/lib/canvas/attribute-table'
import { useCanvasPicking } from '@/composables/canvas/useCanvasPicking'
import { useCanvasInspection } from '@/composables/canvas/useCanvasInspection'
import { useCanvasCamera } from '@/composables/canvas/useCanvasCamera'
import { mapEventBus } from '@/lib/event-bus'
import { useMapToolsStore } from '@/stores/map/map-tools.store'
import { isTextTool } from '@/lib/canvas/annotation-tools'
import type { MapEvents } from '@/types/map.types'
import { useDrawOverlay } from '@/composables/canvas/useDrawOverlay'
import { splitAnnotations } from '@/lib/canvas/canvas-geo'
import { useRoutesService } from '@/services/library/routes.service'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { useEncryptedPointsStore } from '@/stores/library/private-points.store'
import DetailPanelLayout from '@/components/sheet/layouts/DetailPanelLayout.vue'
import AddCanvasLayerDialog from '@/components/library/canvas/AddCanvasLayerDialog.vue'
import CanvasDialog from '@/components/library/canvas/CanvasDialog.vue'
import CanvasLegend from '@/components/library/canvas/data-layer/CanvasLegend.vue'
import CanvasDataLayerSettings from '@/components/library/canvas/data-layer/CanvasDataLayerSettings.vue'
import CanvasDataSourcesDialog from '@/components/library/canvas/CanvasDataSourcesDialog.vue'
import CanvasStackList from '@/components/library/canvas/CanvasStackList.vue'
import {
  CANVAS_STACK,
  type AnnotationRowProps,
  type LayerRowProps,
} from '@/components/library/canvas/canvas-stack-context'
import CanvasToolbar from '@/components/library/canvas/CanvasToolbar.vue'
import CanvasToolOptions from '@/components/library/canvas/CanvasToolOptions.vue'
import ResponsiveDropdown from '@/components/responsive/ResponsiveDropdown.vue'
import type { DataSourceDefinition } from '@/lib/canvas/data-source-catalogue'
import { ItemIcon } from '@/components/ui/item-icon'
import { SectionHeader } from '@/components/ui/section-header'
import { Button } from '@/components/ui/button'
import { Spinner } from '@/components/ui/spinner'
import { EmptyState } from '@/components/ui/empty-state'
import { CloudCheckIcon } from '@/components/ui/icons'
import type { ThemeColor } from '@/lib/color/theme-color'
import * as canvasBody from '@/lib/canvas/canvas-body'
import {
  cloneCanvasBody,
  emptyCanvasBody,
  newCanvasId,
} from '@/lib/canvas/canvas-body'
import {
  importedDataLayer,
  librarySourceLayer,
} from '@/lib/canvas/canvas-layer-factory'
import {
  type CanvasAnnotation,
  type CanvasBody,
  type CanvasDataLayer,
  type CanvasGroup,
  type CanvasLayer,
} from '@/types/canvas.types'
import {
  canvasStack,
  dissolveGroup,
  groupOptions,
  moveInStack,
  parentGroupId,
  type StackAnnotation,
  type StackChange,
  type StackLayer,
} from '@/lib/canvas/canvas-stack'
import {
  BookmarkIcon,
  CloudUploadIcon,
  CloudOffIcon,
  DatabaseIcon,
  Layers3Icon,
  FolderPlusIcon,
  LayersIcon,
  LockIcon,
  PenLineIcon,
  PlusIcon,
  RouteIcon,
  UsersIcon,
} from 'lucide-vue-next'

// The editor owns map interaction even between drawing tools: basemap and
// saved-place POIs must never navigate away from the canvas being edited.
useMapPoiClickSuppression()

const props = defineProps<{ id: string }>()

const router = useRouter()
const { t } = useI18n()
const canvasesStore = useCanvasesStore()
const canvasesService = useCanvasesService()
const collectionsService = useCollectionsService()
const routesService = useRoutesService()
const { canvases } = storeToRefs(canvasesStore)

const syncStore = useSyncStore()

/**
 * A canvas created offline opens under its temporary id. Once its queued
 * create replays, follow the id the server gave it — otherwise the URL
 * points at a canvas that no longer exists and a reload lands nowhere.
 */
watch(
  () => syncStore.resolveId(props.id),
  resolved => {
    if (resolved === props.id) return
    router.replace({
      name: AppRoute.CANVAS_EDITOR,
      params: { id: resolved },
    })
  },
)

const canvas = computed(() => canvases.value.find(c => c.id === props.id))

/** The working copy. Nothing here reaches the server until it is saved. */
const body = ref<CanvasBody>(emptyCanvasBody())
/**
 * The body that is on the server, held by identity rather than by a copy of
 * its text.
 *
 * Every edit replaces the body rather than changing it in place, so "has
 * anything moved" is one comparison — where serialising a canvas that can
 * carry megabytes of imported GeoJSON was the most expensive thing a
 * keystroke did. It also means undoing back to what was saved reads as
 * saved, since the step put the very same body back.
 */
const saved = shallowRef<CanvasBody | null>(null)
const loading = ref(true)
const saving = ref(false)

/** Where the canvas opens, and the "start here" its author can set. */
const camera = useCanvasCamera()

function load() {
  body.value = cloneCanvasBody(canvas.value?.body)
  saved.value = body.value
  camera.open(body.value)
  // Nothing before the canvas was opened is undoable.
  history.reset()
}

// A cold load (opened from a link, or after a reload) has neither the canvas
// nor the collections it references.
;(async () => {
  // A canvas can reference collections and routes, and a cold load has
  // neither — a row with no name is worse than a moment's spinner. One of
  // them failing must still let go of the spinner: a canvas whose routes
  // didn't load is worth editing, and this gate is what lets it save.
  try {
    await Promise.all([
      canvasesService.fetchCanvasById(props.id),
      collectionsService.fetchCollections(),
      routesService.fetchRoutes(),
    ])
  } finally {
    loading.value = false
  }
})()

const isDirty = computed(() => body.value !== saved.value)

/**
 * The row the panel is pointed at, whichever kind it is. A selected mark also
 * opens into its properties and takes the map's halo; a selected layer just
 * reads as selected, since editing one happens elsewhere.
 */
const selectedId = ref<string | null>(null)

/** The mark just drawn, until something else is selected. */
const freshId = ref<string | null>(null)
watch(selectedId, id => {
  if (id !== freshId.value) freshId.value = null
})

/** Only a mark can be the selected *annotation*, which is what the map wants. */
const selectedAnnotationId = computed(() =>
  (body.value.annotations ?? []).some(a => a.id === selectedId.value)
    ? selectedId.value
    : null,
)

/**
 * How each tool is set to draw. Selecting a mark copies its style here, so
 * the next one of its kind matches what you just pointed at.
 */
const drawStyle = useCanvasDrawStyle()

const CROSSHAIR_LABELS: Record<CrosshairAction, string> = {
  addPoint: 'measure.addPoint',
  close: 'library.routeBuilder.closeLoop',
  setCenter: 'radius.setCenter',
  setRadius: 'radius.setRadius',
  startHere: 'library.routeBuilder.point.startHere',
}

const annotations = useCanvasAnnotations({
  styleFor: drawStyle.forTool,
  // The map hands back everything drawn under the pointer; only this canvas
  // knows which of those ids are marks of its own, and the topmost wins.
  eraseTarget: ids =>
    ids.find(id => (body.value.annotations ?? []).some(a => a.id === id)) ??
    null,
  onErase: removeAnnotation,
  onCommit(annotation: CanvasAnnotation) {
    body.value = fileInDestination(
      {
        ...body.value,
        annotations: [...(body.value.annotations ?? []), annotation],
      },
      annotation.id,
    )
    // Open the new mark straight away: naming is nearly always the next
    // thing, and hunting for the row you just created is friction.
    selectedId.value = annotation.id
    freshId.value = annotation.id
    // Text has nothing to show until it is typed, so typing starts at once.
    if (isTextTool(annotation.tool)) editingTextId.value = annotation.id
  },
})

// Selecting a mark takes its style onto the toolbar — the quickest way to
// draw another one like it, and the only traffic between the two: changing a
// setting on the bar never reaches back and restyles the mark you selected.
watch(selectedAnnotationId, id => {
  const annotation = (body.value.annotations ?? []).find(a => a.id === id)
  if (annotation) drawStyle.adopt(annotation)
})

/**
 * One undo stack over the whole editor — the canvas and whatever is
 * half-drawn on it. See `useCanvasHistory` for why they can't be separate.
 */
const history = useCanvasHistory({
  // Flat, and every part replaced rather than changed in place, which is
  // what lets a step be the values themselves — see `useCanvasHistory`.
  snapshot: () => ({ body: body.value, ...annotations.snapshot() }),
  restore: snapshot => {
    body.value = snapshot.body
    annotations.restore(snapshot)
  },
  busy: annotations.isBusy,
})

/**
 * Only a different canvas reloads the working copy.
 *
 * Saving upserts the canvas into the store, so watching the record itself
 * would reload — and reset the undo history — after every autosave.
 */
watch(() => canvas.value?.id, id => id && load(), { immediate: true })

/**
 * Reshaping a committed mark. Off while a tool is armed: a click then belongs
 * to the tool, not to whatever it happens to land on.
 */
const editing = useAnnotationEditing({
  annotations: computed(() => body.value.annotations ?? []),
  selectedId: selectedAnnotationId,
  enabled: computed(() => !annotations.isArmed.value),
  onChange: (id, patch) => patchAnnotation(id, patch),
  onEditText: id => (editingTextId.value = id),
})

/** The text mark or note being typed into on the map. */
const editingTextId = ref<string | null>(null)
const editingText = computed(() =>
  (body.value.annotations ?? []).find(a => a.id === editingTextId.value) ?? null,
)

function commitText(text: string) {
  const id = editingTextId.value
  editingTextId.value = null
  if (!id) return
  // A text mark with no words is nothing at all.
  if (!text) removeAnnotation(id)
  else patchAnnotation(id, { label: text })
}

//
// The map is the workspace: with no tool armed, clicking a mark selects it
// and clicking a layer's feature shows what it is.

const mapToolsStore = useMapToolsStore()

const picking = useCanvasPicking({
  key: 'canvas-editor',
  canvas: () => (canvas.value ? { id: props.id, body: body.value } : null),
  hover: () => !annotations.isArmed.value,
})

const inspection = useCanvasInspection({
  placeName: id => placeName(id),
})

const bookmarksStore = useBookmarksStore()
const pointsStore = useEncryptedPointsStore()
function placeName(id: string) {
  return (
    bookmarksStore.bookmarks.find(bookmark => bookmark.id === id)?.name ??
    Object.values(pointsStore.pointsByCollection)
      .flat()
      .find(point => point.id === id)?.name
  )
}

/** Select a mark from the map, opening any folder it is tucked inside. */
function selectFromMap(id: string) {
  let parent = parentGroupId(body.value, id)
  while (parent) {
    const group = body.value.groups?.find(g => g.id === parent)
    if (group?.collapsed) patchGroup(parent, { collapsed: false })
    parent = parentGroupId(body.value, parent)
  }
  if (selectedId.value === id) {
    const mark = (body.value.annotations ?? []).find(a => a.id === id)
    if (mark && isTextTool(mark.tool)) editingTextId.value = id
  }
  selectedId.value = id
}

function onMapClick(event: MapEvents['click']) {
  const pick = picking.pickAt([event.lngLat.lng, event.lngLat.lat])
  if (pick?.kind === 'mark') {
    inspection.close()
    selectFromMap(pick.id)
    return
  }
  if (selectedAnnotationId.value) selectedId.value = null
  if (pick?.kind === 'feature') inspection.inspect(pick)
  else inspection.close()
}

// Overridden for the editor's lifetime; an armed tool overrides this in turn
// and hands the click back when it is put down.
mapEventBus.setOverride('click', onMapClick)
onScopeDispose(() => mapEventBus.removeOverride('click', onMapClick))

/** The data layer whose features are open as a table, and the row picked. */
const tableLayerId = ref<string | null>(null)
const tableIndex = ref<number | null>(null)
const tableLayer = computed<CanvasDataLayer | null>(() => {
  const found = body.value.layers.find(l => l.id === tableLayerId.value)
  return found?.kind === 'data' ? found : null
})
watch(tableLayerId, () => (tableIndex.value = null))

function showTableFeature(index: number) {
  const layer = tableLayer.value
  const feature = layer?.data.features[index]
  const anchor = feature && featureAnchor(feature)
  if (!layer || !anchor) return
  tableIndex.value = index
  camera.frameBounds(anchor.bounds)
  inspection.inspect({
    kind: 'feature',
    layer,
    properties: feature.properties ?? {},
    position: anchor.center,
  })
}

// Escape belongs to the canvas while there is something for it to let go of,
// rather than closing the sheet underneath.
watch(
  [annotations.isArmed, selectedAnnotationId, inspection.inspected, tableLayerId],
  ([armed, selected, inspected, table]) => {
    mapToolsStore.escapeCapture = armed || !!selected || !!inspected || !!table
  },
)
onScopeDispose(() => (mapToolsStore.escapeCapture = false))

function deleteSelected() {
  if (annotations.isArmed.value || editingTextId.value) return
  const id = selectedAnnotationId.value
  if (id) removeAnnotation(id)
}

function setStartView(set: boolean) {
  body.value = canvasBody.setCamera(body.value, set ? camera.current() : undefined)
}

// One surface, whichever is drawing on it. Reshaping wins while it is
// happening, since a tool cannot be armed at the same time.
useDrawOverlay(computed(() => editing.scene.value ?? annotations.scene.value))

/**
 * Who owns ⌘Z while a text field has focus.
 *
 * Finishing a mark opens its row with the name field focused, which is where
 * you want to be — but mousetrap drops every key pressed inside a field, so
 * undo did nothing there while the toolbar button beside it worked. An empty
 * field has no typing of its own to take back, so the canvas takes the key;
 * once something has been typed, the field keeps it and ⌘Z reverts that
 * instead of throwing away the mark it belongs to.
 */
function canvasOwnsUndo(element: Element) {
  if ((element as HTMLElement).isContentEditable) return false
  return !(element as HTMLInputElement).value
}

useUndoScope({
  undo: () => history.undo(),
  redo: () => history.redo(),
  allowInInput: canvasOwnsUndo,
})

// Esc drops the armed tool before it does anything else — the reflex when a
// tool is live is "get me out of this", not "leave this view".
useHotkeys([
  {
    key: 'esc',
    preventDefault: false,
    handler: () => {
      if (annotations.isArmed.value) annotations.disarm()
      else if (inspection.inspected.value) inspection.close()
      else if (tableLayerId.value) tableLayerId.value = null
      else if (selectedAnnotationId.value) selectedId.value = null
    },
  },
  { key: 'backspace', handler: deleteSelected },
  { key: 'del', handler: deleteSelected },
  { key: 'p', handler: () => annotations.arm('pin') },
  { key: 'l', handler: () => annotations.arm('line') },
  { key: 'r', handler: () => annotations.arm('route') },
  { key: 'o', handler: () => annotations.arm('polygon') },
  { key: 'e', handler: () => annotations.arm('rectangle') },
  { key: 'i', handler: () => annotations.arm('circle') },
  { key: 't', handler: () => annotations.arm('isochrone') },
  { key: 'd', handler: () => annotations.arm('doodle') },
  { key: 'x', handler: () => annotations.arm('erase') },
  { key: 'a', handler: () => annotations.arm('text') },
  { key: 'n', handler: () => annotations.arm('note') },
])

function patchAnnotation(id: string, patch: Partial<CanvasAnnotation>) {
  body.value = canvasBody.patchAnnotation(body.value, id, patch)
}


function removeAnnotation(id: string) {
  if (selectedId.value === id) selectedId.value = null
  body.value = canvasBody.removeAnnotation(body.value, id)
}

// Draw the working copy, so reordering and toggling read on the map at once.
// Claiming the canvas keeps the main map from drawing its saved version
// underneath the copy being edited.
canvasesStore.editingCanvasId = props.id
onScopeDispose(() => {
  canvasesStore.editingCanvasId = null
})

const { fitToLayer } = useCanvasRendering(
  computed(() =>
    canvas.value
      ? [
          {
            id: props.id,
            body: body.value,
            selectedAnnotationId: selectedAnnotationId.value,
            suppressedAnnotationId:
              editing.suppressedId.value ?? editingTextId.value,
          },
        ]
      : [],
  ),
  { key: 'canvas-editor' },
)

/** The stack, bottom first — the order it draws in, and the order the layer
 *  library already lists layers in. */
const stack = computed(() => canvasStack(body.value))

/**
 * A drop, from either list. Only the "this arrived" half is acted on; between
 * the two halves the item belongs nowhere.
 */
function onStackChange(event: StackChange, groupId: string | null = null) {
  const change = event.added ?? event.moved
  if (!change?.element) return
  body.value = moveInStack(body.value, change.element.id, {
    groupId,
    index: change.newIndex,
  })
}

/**
 * What each kind of row binds to. Bound here rather than in the panel because
 * the stack renders at the top level and again inside every group, however
 * deep, and they all have to stay the same row.
 */
function layerProps(entry: StackLayer): LayerRowProps {
  return {
    layer: entry.layer,
    selected: selectedId.value === entry.id,
    onSelect: () => (selectedId.value = entry.id),
    onToggle: (visible: boolean) => patchLayer(entry.id, { visible }),
    onEdit: () => editLayer(entry.layer),
    onRename: (name: string) => patchLayer(entry.id, { name }),
    onRemove: () => removeLayer(entry.id),
    onTable: () => (tableLayerId.value = entry.id),
  }
}

function annotationProps(entry: StackAnnotation): AnnotationRowProps {
  return {
    annotation: entry.annotation,
    expanded: selectedId.value === entry.id,
    fresh: freshId.value === entry.id,
    onToggleExpanded: () =>
      (selectedId.value = selectedId.value === entry.id ? null : entry.id),
    onUpdate: (patch: Partial<CanvasAnnotation>) =>
      patchAnnotation(entry.id, patch),
    onRemove: () => removeAnnotation(entry.id),
    onZoomTo: () => camera.frameAnnotation(entry.annotation),
  }
}

function patchLayer(id: string, patch: Partial<CanvasLayer>) {
  body.value = canvasBody.patchLayer(body.value, id, patch)
}

function addLayer(layer: CanvasLayer) {
  body.value = canvasBody.addLayer(body.value, layer, activeGroupId.value)
  // Show what was just added. The render pass has to put it on the map first,
  // so this waits a tick rather than racing it.
  nextTick(() => fitToLayer(props.id, layer))
}

function removeLayer(id: string) {
  if (selectedId.value === id) selectedId.value = null
  body.value = canvasBody.removeLayer(body.value, id)
}

/**
 * The group new work is filed in — where the pin and drawing tools aim, and
 * where anything added from the panel lands.
 *
 * Read off the selection rather than set on its own: the row you are pointed
 * at is where you are working. Select a group and marks go in it; select
 * something inside a group and they join it there; select a mark at the top
 * level, or nothing at all, and they go back on the canvas. One control, and
 * no second piece of state to fall out of step with the panel.
 */
const activeGroupId = computed<string | null>(() => {
  const id = selectedId.value
  if (!id) return null
  const groups = body.value.groups ?? []
  if (groups.some(group => group.id === id)) return id
  return parentGroupId(body.value, id)
})

/** Null while the eraser is in hand: it has nothing to be set to. */
const drawingTool = computed(() =>
  annotations.tool.value === 'erase' ? null : annotations.tool.value,
)

/** Every group, flattened with its depth, for the toolbar's picker. */
const groupChoices = computed(() => groupOptions(stack.value))

function fileInDestination(next: CanvasBody, id: string): CanvasBody {
  return canvasBody.fileInDestination(next, id, activeGroupId.value)
}

function patchGroup(id: string, patch: Partial<CanvasGroup>) {
  body.value = canvasBody.patchGroup(body.value, id, patch)
}

/**
 * A new group lands on top, empty — inside the current destination if there
 * is one, which is how a group ends up inside another group without dragging
 * anything.
 */
function addGroup() {
  const group: CanvasGroup = {
    id: newCanvasId('cg'),
    name: t('canvases.groups.untitled'),
    visible: true,
    children: [],
  }
  body.value = canvasBody.addGroup(body.value, group, activeGroupId.value)
}

/** Ungrouping keeps what was filed in the group — see `dissolveGroup`. */
function removeGroup(id: string) {
  if (selectedId.value === id) selectedId.value = null
  body.value = dissolveGroup(body.value, id)
}

/**
 * Everything a row needs, handed to the whole tree at once. The stack renders
 * itself at every depth, so passing these down as props would mean each level
 * redeclaring and forwarding all of them.
 */
provide(CANVAS_STACK, {
  layerProps,
  annotationProps,
  isSelected: (id: string) => selectedId.value === id,
  toggleSelected: (id: string) =>
    (selectedId.value = selectedId.value === id ? null : id),
  isDestination: (id: string) => activeGroupId.value === id,
  patchGroup,
  removeGroup,
  onChange: onStackChange,
})

/** Style layers open the layer editor; data layers open their own settings. */
function editLayer(layer: CanvasLayer) {
  if (layer.kind === 'style') {
    router.push({
      name: AppRoute.LAYER_EDITOR,
      params: { id: layer.id },
      query: { canvas: props.id },
    })
    return
  }
  if (layer.kind === 'data') {
    editingDataLayerId.value = layer.id
  }
}

const editingDataLayerId = ref<string | null>(null)

const editingDataLayer = computed<CanvasDataLayer | null>(() => {
  const found = body.value.layers.find(l => l.id === editingDataLayerId.value)
  return found?.kind === 'data' ? found : null
})

const dataSettingsOpen = computed({
  get: () => editingDataLayer.value !== null,
  set: (value: boolean) => {
    if (!value) editingDataLayerId.value = null
  },
})

function patchDataLayer(patch: Partial<CanvasDataLayer>) {
  if (!editingDataLayerId.value) return
  patchLayer(editingDataLayerId.value, patch as Partial<CanvasLayer>)
}

const sourcesOpen = ref(false)
const addOpen = ref(false)
const pickerStep = ref<'library' | 'collection' | 'route' | null>(null)

function createStyleLayer() {
  router.push({ name: AppRoute.LAYER_EDITOR_NEW, query: { canvas: props.id } })
}

function addLibrarySource(source: DataSourceDefinition) {
  addLayer(librarySourceLayer(source))
}

/** A file or URL the sources browser already read and parsed. */
function addImportedData(result: {
  name: string
  collection: unknown
  format: string
}) {
  const { annotations, rest: collection } = splitAnnotations(
    result.collection as CanvasDataLayer['data'],
  )
  body.value = annotations.reduce(
    (next, annotation) =>
      canvasBody.addAnnotation(next, annotation, activeGroupId.value),
    body.value,
  )
  if (!collection.features.length) return

  addLayer(importedDataLayer(result.name, collection, result.format))
}

function openPicker(step: 'library' | 'collection' | 'route') {
  pickerStep.value = step
  addOpen.value = true
}

/**
 * The add menu. There are two ways to put something on a canvas — reach for
 * something you already have, or bring data in — and they read better apart
 * than as one flat list. A dropdown rather than a dialog: most of these open
 * a picker of their own, and a dialog to choose which dialog is a step too
 * many.
 */
const addMenuItems = computed(() => [
  { type: 'label' as const, label: t('canvases.add.groups.yours') },
  {
    type: 'item' as const,
    id: 'collection',
    label: t('canvases.add.options.collection.title'),
    icon: BookmarkIcon,
    onSelect: () => openPicker('collection'),
  },
  {
    type: 'item' as const,
    id: 'route',
    label: t('canvases.add.options.route.title'),
    icon: RouteIcon,
    onSelect: () => openPicker('route'),
  },
  {
    type: 'item' as const,
    id: 'library',
    label: t('canvases.add.options.library.title'),
    icon: Layers3Icon,
    onSelect: () => openPicker('library'),
  },
  {
    type: 'item' as const,
    id: 'people',
    label: t('canvases.add.options.people.title'),
    icon: UsersIcon,
    onSelect: () =>
      addLayer({ id: newCanvasId('cl'), kind: 'people', visible: true }),
  },
  { type: 'separator' as const },
  { type: 'label' as const, label: t('canvases.add.groups.data') },
  {
    type: 'item' as const,
    id: 'sources',
    label: t('canvases.add.options.sources.title'),
    icon: DatabaseIcon,
    onSelect: () => (sourcesOpen.value = true),
  },
  {
    type: 'item' as const,
    id: 'style',
    label: t('canvases.add.options.style.title'),
    icon: PenLineIcon,
    onSelect: createStyleLayer,
  },
])

/**
 * The canvas's own map appearance, in force while it is open. Absent means it
 * follows whatever the app is set to. Called for its effect on the map; the
 * switches themselves live in the header menu.
 */
useCanvasMapSettings(computed(() => body.value.mapSettings))

function setMapSettings(next: CanvasMapSettings | undefined) {
  body.value = canvasBody.setMapSettings(body.value, next)
}

const renameOpen = ref(false)

/**
 * A canvas saves itself.
 *
 * Nothing here is a document you finish and file — it is a map you arrange
 * while looking at it, and a Save button in front of that is a chance to
 * lose work rather than a safeguard. Writes are debounced so a drag is one
 * save rather than sixty, and a change made mid-save queues the next one.
 */
const SAVE_DEBOUNCE_MS = 900
let saveTimer: ReturnType<typeof setTimeout> | undefined
/** A change arrived while a save was in flight; go round again after it. */
let saveAgain = false

async function save() {
  if (!canvas.value) return
  if (saving.value) {
    saveAgain = true
    return
  }

  clearTimeout(saveTimer)
  saveTimer = undefined
  const attempted = body.value
  saving.value = true
  try {
    const written = await canvasesService.saveBody(canvas.value, attempted)
    // What actually reached the server, not what the working copy holds now
    // — it may have moved on while this was away.
    if (written) saved.value = attempted
  } finally {
    saving.value = false
    if (saveAgain) {
      saveAgain = false
      if (isDirty.value) void save()
    }
  }
}

// Shallow: every edit replaces the body, so there is nothing a deep watch
// would catch — only a walk of every feature in it to find that out.
watch(body, () => {
  if (!canvas.value || !isDirty.value) return
  clearTimeout(saveTimer)
  saveTimer = setTimeout(() => void save(), SAVE_DEBOUNCE_MS)
})

// Closing the editor shouldn't drop the last second of work.
onScopeDispose(() => {
  clearTimeout(saveTimer)
  if (isDirty.value) void save()
})

/** Leaving is just a navigation now: whatever was open is already saved. */
function close() {
  router.push({ name: AppRoute.LIBRARY_CANVASES })
}

const displayName = computed(() => canvasesService.displayName(canvas.value))

/** Anything still to write, whether it is in flight or waiting on the debounce. */
const pending = computed(() => saving.value || isDirty.value)

/**
 * Saved on this device but not yet on the server — the edit is in the
 * queue, waiting for a connection. Distinct from "Saved", which claims the
 * work is backed up; saying that offline would be a lie about where the
 * only copy lives.
 */
const savedLocally = computed(
  () => !pending.value && syncStore.hasPendingFor(props.id),
)

const saveStatus = computed(() => {
  if (pending.value) return t('canvases.saving')
  if (savedLocally.value) return t('canvases.savedLocally')
  return t('canvases.saved')
})
</script>

<template>
  <!-- peek-header: minimized on a phone, the sheet shows just this header —
       the map, and the toolbar over it, are the workspace while drawing. -->
  <DetailPanelLayout peek-header>
    <template #title>
      <div class="flex items-center gap-2 min-w-0">
        <!-- A canvas saves itself, so where that got to is a property of the
             canvas rather than a control beside it — it rides on its icon,
             the way a status dot rides on an avatar. -->
        <div v-if="canvas" class="relative shrink-0" :title="saveStatus">
          <ItemIcon
            :icon="canvas.icon ?? 'MapIcon'"
            :color="(canvas.iconColor as ThemeColor) ?? 'iris'"
            size="sm"
          />
          <span
            class="absolute -bottom-1 -right-1 rounded-full bg-background p-0.5 text-muted-foreground"
          >
            <CloudUploadIcon v-if="pending" class="size-3 animate-pulse" />
            <CloudOffIcon
              v-else-if="savedLocally"
              class="size-3 text-amber-600 dark:text-amber-500"
            />
            <CloudCheckIcon v-else class="size-3" />
          </span>
          <span class="sr-only" aria-live="polite">{{ saveStatus }}</span>
        </div>
        <div class="min-w-0">
          <h4 class="text-base font-semibold truncate flex items-center gap-1.5">
            <span class="truncate">{{ displayName }}</span>
            <LockIcon
              v-if="canvas?.scheme === 'user-e2ee'"
              class="size-3 shrink-0 text-muted-foreground"
            />
          </h4>
          <p
            v-if="canvas?.description"
            class="text-xs text-muted-foreground truncate"
          >
            {{ canvas.description }}
          </p>
        </div>
      </div>
    </template>

    <template #actions>
      <CanvasContextMenu
        v-if="canvas"
        :canvas="canvas"
        :map-settings="body.mapSettings"
        :body="body"
        :has-start-view="!!body.camera"
        @update:map-settings="setMapSettings"
        @set-start-view="setStartView"
        @edit="renameOpen = true"
        @deleted="close"
      />
    </template>

    <div v-if="loading && !canvas" class="py-12 flex justify-center">
      <Spinner />
    </div>

    <EmptyState
      v-else-if="!canvas"
      :icon="LayersIcon"
      :title="t('canvases.notFound')"
    />

    <div v-else class="space-y-5">
      <section class="space-y-2">
        <SectionHeader size="lg" :title="t('canvases.stack.title')">
          <template #trailing>
            <div class="flex items-center gap-0.5 -mr-1">
              <Button
                variant="ghost"
                size="icon"
                class="size-8"
                :title="t('canvases.groups.add')"
                :aria-label="t('canvases.groups.add')"
                @click="addGroup"
              >
                <FolderPlusIcon class="size-4" />
              </Button>
              <ResponsiveDropdown
                :items="addMenuItems"
                align="end"
                :title="t('canvases.add.trigger')"
              >
                <template #trigger>
                  <Button
                    variant="ghost"
                    size="icon"
                    class="size-8"
                    :title="t('canvases.add.trigger')"
                    :aria-label="t('canvases.add.trigger')"
                  >
                    <PlusIcon class="size-4" />
                  </Button>
                </template>
              </ResponsiveDropdown>
            </div>
          </template>
        </SectionHeader>

        <!-- Bottom of the list draws first, matching how the layer library
             reads. Every list in the tree shares one sortable group, so a
             drag can cross into and out of a folder at any depth. -->
        <CanvasStackList v-if="stack.length" :entries="stack" />

        <EmptyState
          v-else
          variant="card"
          :icon="LayersIcon"
          :title="t('canvases.stack.empty')"
          :description="t('canvases.stack.emptyHint')"
        >
          <ResponsiveDropdown
            :items="addMenuItems"
            align="center"
            :title="t('canvases.add.trigger')"
          >
            <template #trigger>
              <Button variant="outline" size="sm">
                <PlusIcon class="size-3.5" />
                {{ t('canvases.add.trigger') }}
              </Button>
            </template>
          </ResponsiveDropdown>
        </EmptyState>
      </section>
    </div>

    <AddCanvasLayerDialog
      v-model:open="addOpen"
      :step="pickerStep"
      @add="addLayer"
    />
    <CanvasDataSourcesDialog
      v-model:open="sourcesOpen"
      @add-library="addLibrarySource"
      @add-file="addImportedData"
    />
    <CanvasDialog v-model:open="renameOpen" :canvas="canvas" />
    <CanvasFeaturePopup
      :inspected="inspection.inspected.value"
      @close="inspection.close"
    />
    <CanvasAttributeTable
      :layer="tableLayer"
      :active-index="tableIndex"
      @close="tableLayerId = null"
      @select="showTableFeature"
    />
    <CanvasTextEditor
      v-if="editingText"
      :key="editingText.id"
      :annotation="editingText"
      @commit="commitText"
    />
    <CanvasLegend :body="body" />
    <CanvasDataLayerSettings
      v-model:open="dataSettingsOpen"
      :layer="editingDataLayer"
      @update="patchDataLayer"
    />

    <!-- Over the map, not in the panel: drawing is what you do most here. -->
    <Teleport v-if="canvas" to="body">
      <!-- Centred over the *map*, not the viewport: on desktop the sheet
           takes the left 26rem, and a toolbar centred on the window sits
           half-over it and collides with the sheet's own controls.
           z sits between the mobile sheet's overlay (30) and its content
           (40), so dragging the sheet up slides it over the toolbar rather
           than leaving the tools floating on top of the panel. -->
      <div
        class="fixed z-[35] top-3 inset-x-0 md:left-104 pointer-events-none flex justify-center px-3"
      >
        <CanvasToolbar
          :tool="annotations.tool.value"
          :can-finish="annotations.canFinish.value"
          :can-undo="history.canUndo.value"
          :can-route="annotations.canRoute.value"
          :can-undo-edit="history.canUndo.value"
          :can-redo-edit="history.canRedo.value"
          :vertex-count="annotations.vertexCount.value"
          :groups="groupChoices"
          :group-id="activeGroupId"
          @update:group-id="id => (selectedId = id)"
          @arm="annotations.arm"
          @finish="annotations.finish"
          @undo="history.undo"
          @undo-edit="history.undo"
          @redo-edit="history.redo"
        >
          <!-- The armed tool's own settings, on the toolbar's second row. -->
          <template #options>
            <CanvasToolOptions
              v-if="drawingTool"
              :tool="drawingTool"
              :style="drawStyle.forTool(drawingTool)"
              :route-mode="annotations.routeMode.value"
              :isochrone-mode="annotations.isochroneMode.value"
              :isochrone-minutes="annotations.isochroneMinutes.value"
              :is-busy="
                annotations.isSnapping.value ||
                annotations.isFetchingIsochrone.value
              "
              @update:style="patch => drawStyle.set(drawingTool!, patch)"
              @update:route-mode="value => (annotations.routeMode.value = value)"
              @update:isochrone-mode="
                value => (annotations.isochroneMode.value = value)
              "
              @update:isochrone-minutes="
                value => (annotations.isochroneMinutes.value = value)
              "
            />
          </template>
          <template v-if="annotations.crosshair.action.value" #placement>
            <MapCrosshair
              :container="annotations.crosshair.container.value"
              :point="annotations.crosshair.target.value?.point ?? null"
              :label="t(CROSSHAIR_LABELS[annotations.crosshair.action.value])"
              @place="annotations.crosshair.place"
            />
          </template>
        </CanvasToolbar>
      </div>
    </Teleport>
  </DetailPanelLayout>
</template>
