/**
 * Draws canvases on the map.
 *
 * Used twice, with the same code: the map draws every canvas the user has
 * switched on, and the canvas editor draws the one being edited (its working
 * copy, so reordering and toggling read immediately). Both hand over a list;
 * this reconciles it against what is currently on the map.
 *
 * Every id is namespaced by the *instance key* and then the canvas, because
 * two renderers are routinely alive at once: the main map draws the canvases
 * you have switched on, while the editor draws the working copy of the one
 * you have open. Sharing ids between them meant each instance's bookkeeping
 * described layers the other had already replaced, and the engine ended up
 * asked to drop a source a live layer was still using.
 *
 * Sources are added by hand rather than inlined into `addLayer`: the engine
 * refuses to drop a source a layer still uses, so re-adding one every render
 * pass both failed and refetched every tile. Both sources and layers are
 * cached against what is already on the map, and a pass only touches what
 * genuinely changed — a reorder moves layers, a visibility toggle flips one
 * flag, and new GeoJSON goes straight into the live source. This is what
 * keeps editing responsive: rebuilding a source drops every layer drawn from
 * it, so a render pass that rebuilds everything is one the user can feel.
 */

import { withEmissive } from '@/lib/map/style/mapbox-style-compat'
import { onScopeDispose, watch, type ComputedRef } from 'vue'
import { storeToRefs } from 'pinia'
import { useMapStore } from '@/stores/map/map.store'
import { mapEventBus } from '@/lib/event-bus'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { useEncryptedPointsStore } from '@/stores/library/private-points.store'
import { useCollectionsStore } from '@/stores/library/collections.store'
import type { MapStrategy } from '@/services/map/strategies/map-strategy'
import { NON_OVERLAY_LAYER_TYPES, type Layer } from '@/types/map.types'
import type {
  CanvasAnnotation,
  CanvasBody,
  CanvasLayer,
} from '@/types/canvas.types'
import {
  selectSavedPlaces,
  buildSavedPlacesGeoJSON,
  savedPlaceIconSpecs,
  type CollectionStyle,
} from '@/lib/layers/saved-places-features'
import { ensureIconImages } from '@/lib/map/images/map-icon-images'
import { resolveSpecBounds } from '@/services/layers/layer-bounds.service'
import {
  annotationIconSpecs,
  annotationMarkerSpecs,
} from '@/lib/canvas/annotation-style'
import { ensureMarkerImages } from '@/lib/map-marker'
import { canvasStack, stackDrawOrder } from '@/lib/canvas/canvas-stack'
import { presetLayers } from '@/lib/canvas/data-presets'
import { useRoutesStore } from '@/stores/library/routes.store'
import {
  useFriendLocationFeatures,
} from '@/composables/friends/useFriendLocationFeatures'
import { themeColorToHex } from '@/lib/color/theme-color'
import { useThemeStore } from '@/stores/theme.store'
import {
  BOOKMARKS_CIRCLES_LAYER_CONFIG,
  BOOKMARKS_ICONS_LAYER_CONFIG,
} from '@/lib/layers/core-layers'
import {
  type SourceSignature,
  sourceSignature,
} from '@/lib/canvas/render/source-signature'
import {
  EMPTY_PLAN,
  scopedId,
  toLayer,
  type LayerPlan,
} from '@/lib/canvas/render/layer-plans'
import { annotationRunPlan } from '@/lib/canvas/render/annotation-layers'


export interface RenderableCanvas {
  id: string
  body: CanvasBody
  /** Id of the annotation currently selected, drawn with a halo. */
  selectedAnnotationId?: string | null
  /**
   * A mark the overlay is drawing instead — one being reshaped. Held out of
   * the style so it isn't painted twice, slightly out of step with itself.
   */
  suppressedAnnotationId?: string | null
}


export function useCanvasRendering(
  canvases: ComputedRef<RenderableCanvas[]>,
  options: { key: string },
) {
  const mapStore = useMapStore()
  const themeStore = useThemeStore()

  const layersStore = useLayersStore()
  const collectionsStore = useCollectionsStore()
  const routesStore = useRoutesStore()
  const { peopleFeatures } = useFriendLocationFeatures()
  const bookmarksStore = useBookmarksStore()
  const pointsStore = useEncryptedPointsStore()
  const { layers: libraryLayers } = storeToRefs(layersStore)

  /**
   * Layer id → the configuration on the map, so an unchanged layer is left
   * alone. Insertion order is the order the engine holds them in, which is
   * what a reorder is checked against.
   */
  let mountedLayers = new Map<string, string>()
  /** Layer id → whether it is currently switched on. */
  let mountedVisible = new Map<string, boolean>()
  /** Source id → the signature currently on the map, so we rebuild on change. */
  let mountedSources = new Map<string, SourceSignature>()

  function collectionPlaces(layer: Extract<CanvasLayer, { kind: 'collection' }>) {
    const collection = collectionsStore.collections.find(
      c => c.id === layer.collectionId,
    )
    const style: CollectionStyle = {
      icon: layer.icon ?? collection?.icon,
      iconPack: collection?.iconPack ?? undefined,
      iconColor: layer.iconColor ?? collection?.iconColor,
    }
    return selectSavedPlaces({
      bookmarks: bookmarksStore.bookmarks,
      pointsByCollection: pointsStore.pointsByCollection,
      visibility: {
        enabled: true,
        frequents: false,
        uncategorized: false,
        collectionIds: new Set([layer.collectionId]),
      },
      collectionStyles: { [layer.collectionId]: style },
      resolveColor: themeColorToHex,
    })
  }

  /**
   * What one canvas layer resolves to. Pure apart from registering sprite
   * images, which have to be on the map before a symbol layer referencing
   * them is added.
   */
  function planLayer(
    strategy: MapStrategy,
    canvasId: string,
    layer: CanvasLayer,
  ): LayerPlan {
    const layerId = scopedId(options.key, canvasId, layer.id)
    const sourceId = scopedId(options.key, canvasId, layer.id, '-source')

    if (layer.kind === 'style' || layer.kind === 'library') {
      const configuration =
        layer.kind === 'style'
          ? ({ ...layer.configuration } as Record<string, unknown>)
          : (() => {
              const source = libraryLayers.value.find(
                l => l.id === layer.layerId,
              )
              // A borrowed layer that no longer exists, or one with no style
              // layer of its own (markers, imagery), has nothing to copy.
              if (!source || NON_OVERLAY_LAYER_TYPES.has(source.type)) {
                return null
              }
              return { ...source.configuration } as Record<string, unknown>
            })()

      if (!configuration) return EMPTY_PLAN

      const spec = configuration.source
      if (spec && typeof spec === 'object') {
        const { id: _id, ...options } = spec as Record<string, unknown>
        return {
          sources: { [sourceId]: options },
          layers: [toLayer(layerId, { ...configuration, source: sourceId }, layer.visible)],
        }
      }
      // The layer names a source the basemap style provides; reuse it rather
      // than duplicating something we don't own.
      return { sources: {}, layers: [toLayer(layerId, configuration, layer.visible)] }
    }

    if (layer.kind === 'data') {
      // One source, however many layers the render mode needs. A remote
      // dataset is handed to the engine as a URL so the canvas never carries
      // its bytes.
      return {
        sources: {
          [sourceId]: { type: 'geojson', data: layer.url ?? layer.data },
        },
        layers: presetLayers(layer.render, sourceId, layer.style).map(preset =>
          toLayer(
            scopedId(options.key, canvasId, layer.id, preset.suffix),
            preset.configuration,
            layer.visible,
          ),
        ),
      }
    }

    if (layer.kind === 'route') {
      const route = routesStore.getRouteById(layer.routeId)
      const geometry = route?.body?.geometry
      // A route whose body hasn't decrypted on this device yet has nothing to
      // draw; it comes back on its own once the seed lands.
      if (!geometry?.length) return EMPTY_PLAN
      const color = layer.color ?? '#2563eb'
      return {
        sources: {
          [sourceId]: {
            type: 'geojson',
            data: {
              type: 'Feature',
              geometry: { type: 'LineString', coordinates: geometry },
              properties: {},
            },
          },
        },
        layers: [
          toLayer(
            scopedId(options.key, canvasId, layer.id, '-case'),
            {
              type: 'line',
              source: sourceId,
              layout: { 'line-cap': 'round', 'line-join': 'round' },
              paint: { 'line-color': '#ffffff', 'line-width': 8, 'line-opacity': 0.8 },
            },
            layer.visible,
          ),
          toLayer(
            scopedId(options.key, canvasId, layer.id, '-line'),
            {
              type: 'line',
              source: sourceId,
              layout: { 'line-cap': 'round', 'line-join': 'round' },
              paint: { 'line-color': color, 'line-width': 4 },
            },
            layer.visible,
          ),
        ],
      }
    }

    if (layer.kind === 'people') {
      const features = peopleFeatures(layer.friendHandles)
      if (!features.features.length) return EMPTY_PLAN
      return {
        sources: { [sourceId]: { type: 'geojson', data: features } },
        layers: [
          toLayer(
            scopedId(options.key, canvasId, layer.id, '-halo'),
            {
              type: 'circle',
              source: sourceId,
              paint: {
                'circle-color': ['get', 'color'],
                'circle-radius': 11,
                'circle-opacity': 0.25,
              },
            },
            layer.visible,
          ),
          toLayer(
            scopedId(options.key, canvasId, layer.id, '-dot'),
            {
              type: 'circle',
              source: sourceId,
              paint: {
                'circle-color': ['get', 'color'],
                'circle-radius': 6,
                'circle-stroke-width': 2,
                'circle-stroke-color': '#ffffff',
              },
            },
            layer.visible,
          ),
          toLayer(
            scopedId(options.key, canvasId, layer.id, '-label'),
            {
              type: 'symbol',
              source: sourceId,
              layout: {
                'text-field': ['get', 'name'],
                'text-size': 12,
                'text-anchor': 'top',
                'text-offset': [0, 1],
                'text-optional': true,
              },
              paint: {
                'text-color': '#111827',
                'text-halo-color': '#ffffff',
                'text-halo-width': 1.2,
              },
            },
            layer.visible,
          ),
        ],
      }
    }

    // Collections: one GeoJSON source, a circle per place, and a glyph on top
    // once the dot is big enough — the same two-layer treatment saved places
    // already get on the main map.
    const places = collectionPlaces(layer)
    void ensureIconImages(strategy.mapInstance, savedPlaceIconSpecs(places))

    return {
      sources: {
        [sourceId]: { type: 'geojson', data: buildSavedPlacesGeoJSON(places) },
      },
      layers: [
        toLayer(
          scopedId(options.key, canvasId, layer.id, '-circles'),
          { ...BOOKMARKS_CIRCLES_LAYER_CONFIG.configuration, source: sourceId },
          layer.visible,
        ),
        toLayer(
          scopedId(options.key, canvasId, layer.id, '-icons'),
          { ...BOOKMARKS_ICONS_LAYER_CONFIG.configuration, source: sourceId },
          layer.visible,
        ),
      ],
    }
  }

  /**
   * Annotations draw as one bucket per canvas — a fill, its outline, a dot for
   * pins and a label — rather than a layer each. They are always added last,
   * so marks you made sit above the data you brought.
   *
   * Committed marks only. Whatever is being drawn right now is painted on the
   * overlay canvas instead, so the pointer never drives a style change.
   */
  function planAnnotations(
    strategy: MapStrategy,
    canvas: RenderableCanvas,
    /**
     * The run's name on the map. Taken from the mark at the bottom of the
     * run *before* anything is held out of it — a hidden or reshaped mark
     * must not rename the run around it, or the whole run comes off the map
     * and goes back on, which is the flash this all exists to avoid.
     */
    scope: string,
    run: CanvasAnnotation[],
  ): LayerPlan {
    const annotations = run.filter(
      annotation => annotation.id !== canvas.suppressedAnnotationId,
    )
    if (!annotations.length) return EMPTY_PLAN

    const sourceId = scopedId(options.key, canvas.id, scope, '-source')
    const id = (suffix: string) => scopedId(options.key, canvas.id, scope, suffix)
    // A pin's glyph — or its whole baked marker — has to be on the map before
    // the layer that names it.
    void ensureIconImages(strategy.mapInstance, annotationIconSpecs(annotations))
    void ensureMarkerImages(
      strategy.mapInstance as never,
      annotationMarkerSpecs(annotations, themeColorToHex, themeStore.isDark),
    )

    return annotationRunPlan(annotations, {
      sourceId,
      id,
      selectedAnnotationId: canvas.selectedAnnotationId,
      isDark: themeStore.isDark,
    })
  }

  function render() {
    const strategy = mapStore.getMapStrategy()
    if (!strategy) return

    /** Source id → its signature, and the spec itself to hand over. */
    const nextSources = new Map<string, SourceSignature>()
    const specs = new Map<string, Record<string, unknown>>()
    /** Layer id → serialised configuration, the key for "has this changed". */
    const nextLayers = new Map<string, string>()
    /**
     * Kept apart from the configuration: a switch flipping is one call to the
     * engine, where a changed configuration means taking the layer off and
     * putting it back — and putting it back moves it to the top of the style.
     */
    const nextVisible = new Map<string, boolean>()
    /** Every layer this pass wants, bottom first — the order it must draw in. */
    const ordered: { layer: Layer; visible: boolean }[] = []
    /** Which sources a layer draws from, for "did one of them get rebuilt". */
    const drawnFrom = new Map<string, string[]>()

    function collect(plan: LayerPlan, visible: boolean) {
      for (const [id, spec] of Object.entries(plan.sources)) {
        nextSources.set(id, sourceSignature(spec))
        specs.set(id, spec)
      }
      for (const layer of plan.layers) {
        layer.configuration = withEmissive(
          layer.configuration as { type: string },
          mapStore.settings.engine,
        ) as typeof layer.configuration
        nextLayers.set(layer.id, JSON.stringify(layer.configuration))
        nextVisible.set(layer.id, visible)
        ordered.push({ layer, visible })
      }
      const sources = Object.keys(plan.sources)
      for (const layer of plan.layers) drawnFrom.set(layer.id, sources)
    }

    for (const canvas of canvases.value) {
      // Bottom of the stack draws first, matching how the panel reads.
      // Marks are gathered into runs: consecutive ones share a source and a
      // set of style layers, so a canvas whose marks sit together — which is
      // most of them — still costs the one bundle it used to.
      let run: { annotation: CanvasAnnotation; visible: boolean }[] = []
      const flushRun = () => {
        if (!run.length) return
        const plan = planAnnotations(
          strategy,
          canvas,
          // Named after the mark at the bottom of the run as the stack has
          // it, not as the run ends up drawn: hiding that mark, or picking
          // it up to reshape, must not rename the run around it.
          `annotations:${run[0].annotation.id}`,
          run.filter(entry => entry.visible).map(entry => entry.annotation),
        )
        if (plan.layers.length) collect(plan, true)
        run = []
      }

      for (const { item, visible } of stackDrawOrder(
        canvasStack(canvas.body ?? { layers: [] }),
      )) {
        if (item.kind === 'annotation') {
          run.push({ annotation: item.annotation, visible })
          continue
        }
        flushRun()
        collect(planLayer(strategy, canvas.id, item.layer), visible)
      }
      flushRun()
    }

    /**
     * Changed sources, split by what the change costs: data a live source can
     * take in place, and everything else, which has to come down and go back
     * up with every layer drawn from it.
     */
    const updating = new Map<string, unknown>()
    const rebuilding = new Set<string>()
    for (const [id, signature] of nextSources) {
      const previous = mountedSources.get(id)
      if (previous?.shape === signature.shape) {
        // Only the features changed, which a live source will take as it is.
        if (previous.data !== signature.data) {
          updating.set(id, specs.get(id)!.data)
        }
        continue
      }
      rebuilding.add(id)
    }

    const onRebuiltSource = (layerId: string) =>
      (drawnFrom.get(layerId) ?? []).some(id => rebuilding.has(id))

    // Nothing may reference a source we are about to drop — the engine
    // refuses outright, and the failed drop used to leave the next addSource
    // colliding with the source it thought it had removed. So layers come off
    // first: the ones going away, and the ones sitting on a rebuilt source.
    for (const id of [...mountedLayers.keys()]) {
      if (!nextLayers.has(id) || onRebuiltSource(id)) {
        strategy.removeLayer(id)
        mountedLayers.delete(id)
      }
    }

    for (const id of mountedSources.keys()) {
      if (!nextSources.has(id) || rebuilding.has(id)) strategy.removeSource(id)
    }

    for (const [id, spec] of specs) {
      if (rebuilding.has(id)) strategy.addSource(id, spec)
    }

    for (const [id, data] of updating) strategy.setSourceData(id, data)

    /**
     * Where the style stops matching what the stack now says, and everything
     * from there up has to be laid down again.
     *
     * The engine has no "move this layer": adding one puts it on top. So a
     * pass keeps the longest run of layers that are already unchanged *and*
     * already in the right order, and re-adds the rest in order above it.
     * Skipping unchanged layers wherever they sat is what used to make a
     * reorder a no-op — nothing about a layer says where it draws, so two
     * swapped layers both looked untouched and the map never heard about it.
     */
    const mounted = [...mountedLayers.keys()]
    let held = 0
    let from = ordered.length
    for (const [index, { layer }] of ordered.entries()) {
      const unchanged = mountedLayers.get(layer.id) === nextLayers.get(layer.id)
      if (unchanged && mounted[held] === layer.id) {
        held++
        continue
      }
      from = index
      break
    }

    for (const [index, { layer, visible }] of ordered.entries()) {
      if (index < from) {
        // Untouched and already in the right place; only its switch can have
        // moved, and that is one call rather than a rebuild.
        if (mountedVisible.get(layer.id) !== visible) {
          strategy.toggleLayerVisibility(layer.id, visible)
        }
        continue
      }
      strategy.addLayer(layer, true)
      strategy.toggleLayerVisibility(layer.id, visible)
    }

    mountedLayers = nextLayers
    mountedVisible = nextVisible
    mountedSources = nextSources
  }

  function teardown() {
    const strategy = mapStore.getMapStrategy()
    if (!strategy) return
    mountedLayers.forEach((_configuration, id) => strategy.removeLayer(id))
    mountedSources.forEach((_signature, id) => strategy.removeSource(id))
    mountedLayers = new Map()
    mountedVisible = new Map()
    mountedSources = new Map()
  }

  // Shallow: a canvas body is replaced rather than changed in place, both in
  // the editor's working copy and in the store, so the list changes identity
  // whenever anything in it does. A deep watch would only add a walk of every
  // feature on the canvas — and a canvas can carry megabytes of them.
  watch(canvases, render, { immediate: true })

  // Turning the map to night changes what a label has to be to stay readable,
  // and nothing else would prompt a redraw for it.
  watch(() => themeStore.isDark, render)

  // A route layer has nothing to draw until its route loads, which on a cold
  // load can land after the canvas.
  watch(() => routesStore.routes, render)

  // The basemap style change drops every layer we added, so put them all back.
  function redraw() {
    mountedLayers = new Map()
    mountedVisible = new Map()
    mountedSources = new Map()
    render()
  }
  mapEventBus.on('style.load', redraw)

  /**
   * Fly to a canvas layer's data.
   *
   * Called when a layer is first added: whatever you just picked is rarely
   * under the current view, and an overlay you can't see reads as one that
   * didn't work. A layer whose extent can't be determined — bare tile
   * templates, an empty collection — leaves the camera alone.
   */
  async function fitToLayer(canvasId: string, layer: CanvasLayer) {
    const strategy = mapStore.getMapStrategy()
    if (!strategy) return

    const plan = planLayer(strategy, canvasId, layer)
    const specs = Object.values(plan.sources)
    if (!specs.length) return

    const bounds = await resolveSpecBounds(specs[0])
    if (!bounds) return
    strategy.fitBounds(bounds, { padding: 80, duration: 900 })
  }

  onScopeDispose(() => {
    mapEventBus.off('style.load', redraw)
    teardown()
  })

  // `render` is here for the tests, which drive a pass and read what the
  // engine was asked to do; everything else happens on its own.
  return { render, fitToLayer }
}
