import type { CanvasAnnotation } from '@/types/canvas.types'
import { annotationStyle } from '@/lib/canvas/annotation-style'
import { markerLayers, type MarkerShape } from '@/lib/map-marker'
import type {
  AnnotationStrokeCap,
  AnnotationStrokeStyle,
} from '@/types/canvas.types'
import {
  BOOKMARKS_ICONS_LAYER_CONFIG,
  MARKER_CIRCLE_RADIUS,
  MARKER_CONTRAST_COLOR,
  MARKER_ICON_SIZE,
} from '@/lib/layers/core-layers'
import { annotationsCollection } from '@/lib/canvas/annotation-features'
import { themeColorToHex } from '@/lib/color/theme-color'
import { toLayer, type LayerPlan } from '@/lib/canvas/render/layer-plans'
import { isAreaTool } from '@/lib/canvas/canvas-geo'
import { isTextTool } from '@/lib/canvas/annotation-tools'

const TEXT_TOOLS = ['literal', ['text', 'note']]

/** The mark's own colour at a third strength. */
const SELECTED_GLOW = [
  'let',
  'rgba',
  ['to-rgba', ['to-color', ['get', 'color']]],
  [
    'rgba',
    ['at', 0, ['var', 'rgba']],
    ['at', 1, ['var', 'rgba']],
    ['at', 2, ['var', 'rgba']],
    0.35,
  ],
]

/** Room between a plate's edge and its words, in pixels: top, right, bottom, left. */
const TEXT_PLATE_PADDING = [3, 7, 3, 7]
const NOTE_PADDING = [8, 10, 8, 10]

/**
 * The bare glyph a `disc` pin wears, under the same image-id scheme saved
 * places use — a pin on a canvas is the same kind of thing as a pin in your
 * library, so it draws from the same registered images.
 */
const PIN_GLYPH_IMAGE = (
  BOOKMARKS_ICONS_LAYER_CONFIG.configuration.layout as
    | Record<string, unknown>
    | undefined
)?.['icon-image']

/**
 * Label colours follow the basemap's lighting, the way the basemap's own
 * labels do: dark text inside a light halo by day, light text inside a dark
 * one at night. A label that doesn't turn with the map is illegible half the
 * time — white-on-white by day, or a dark smear at night.
 *
 * The app's dark mode is what drives the lighting today: it is the only
 * thing that sets Mapbox's `lightPreset` or reloads MapLibre's style. If the
 * preset ever becomes settable on its own, this should read it instead.
 */
const LABEL_COLORS = {
  day: { text: '#1f2937', halo: '#ffffff', haloWidth: 1.2 },
  // A dark halo needs a little more of itself to read against bright ground.
  night: { text: '#f9fafb', halo: '#0b1220', haloWidth: 1.5 },
} as const

/**
 * Paint keys that take an emissive strength, by layer type.
 *
 * Mapbox Standard lights the map: at night everything is dimmed as though
 * the sun had gone down, which is right for buildings and wrong for a mark
 * someone drew. Emissive strength says "this makes its own light", so a
 * canvas keeps the colour it was given whatever the hour. MapLibre has no
 * such property and rejects the layer outright, so this only goes on where
 * the engine understands it.
 */
/**
 * Dash patterns, in multiples of the line's own width so they hold their
 * proportions as a stroke thickens. `line-dasharray` is one of the few paint
 * properties neither engine will read from a feature, so each pattern gets
 * its own layer and the features are filtered between them.
 */
const STROKE_DASHES: Record<string, number[] | undefined> = {
  solid: undefined,
  dashed: [2, 1.5],
  dotted: [0.2, 1.8],
}

/**
 * What a run of marks asks the style for: only the layers its marks use. Dash and
 * cap cannot be read from a feature, so each pair in use gets its own line layer.
 */
interface RunLayers {
  strokes: { style: AnnotationStrokeStyle; cap: AnnotationStrokeCap }[]
  /** The marker shapes its pins wear; one set of layers each. */
  shapes: MarkerShape[]
  fill: boolean
  labels: boolean
  /** Text marks drawn bare or with a halo, and those on a plate. */
  texts: boolean
  plates: boolean
  notes: boolean
}

export function runLayers(annotations: CanvasAnnotation[]): RunLayers {
  const strokes = new Map<
    string,
    { style: AnnotationStrokeStyle; cap: AnnotationStrokeCap }
  >()
  const shapes = new Set<MarkerShape>()
  let fill = false
  let labels = false
  let texts = false
  let plates = false
  let notes = false

  for (const annotation of annotations) {
    const style = annotationStyle(annotation)
    if (isTextTool(annotation.tool)) {
      if (!annotation.label) continue
      if (annotation.tool === 'note') notes = true
      else if (style.textBackground === 'plate') plates = true
      else texts = true
      continue
    }
    if (annotation.tool === 'pin') {
      shapes.add(style.markerShape)
    } else {
      // Pins draw no stroke, so they ask for no line layer.
      strokes.set(`${style.strokeStyle}|${style.strokeCap}`, {
        style: style.strokeStyle,
        cap: style.strokeCap,
      })
    }
    if (isAreaTool(annotation.tool)) fill = true
    if (annotation.label && annotation.labelVisible !== false) labels = true
  }

  return {
    strokes: [...strokes.values()],
    shapes: [...shapes],
    fill,
    labels,
    texts,
    plates,
    notes,
  }
}

/**
 * The source and layers one run of marks draws with. `id` names a layer from
 * its suffix, so two renderers stay off each other's layers.
 */
export function annotationRunPlan(
  annotations: CanvasAnnotation[],
  {
    sourceId,
    id,
    selectedAnnotationId,
    isDark,
  }: {
    sourceId: string
    id: (suffix: string) => string
    selectedAnnotationId: string | null | undefined
    isDark: boolean
  },
): LayerPlan {
  const labels = isDark ? LABEL_COLORS.night : LABEL_COLORS.day
  // Only what this run's marks actually draw with — see `runLayers`.
  const needed = runLayers(annotations)
  const selected = annotations.some(
    annotation => annotation.id === selectedAnnotationId,
  )

  return {
    sources: {
      [sourceId]: {
        type: 'geojson',
        data: annotationsCollection(
          annotations,
          selectedAnnotationId ?? null,
          themeColorToHex,
          isDark,
        ),
      },
    },
    layers: [
      ...(needed.fill
        ? [
            toLayer(
              id('-fill'),
              {
                type: 'fill',
                source: sourceId,
                filter: ['==', ['geometry-type'], 'Polygon'],
                paint: {
                  'fill-color': ['get', 'fillColor'],
                  'fill-opacity': ['get', 'fillOpacity'],
                },
              },
              true,
            ),
          ]
        : []),
      // One layer per dash pattern and cap in the run, and only the pairs
      // actually in it.
      //
      // Neither can be read from a feature. The dash because no engine
      // will; the cap because the engines pick the *dash texture* from a
      // constant `line-cap` — round dashes for a round cap, which is what
      // makes a dotted line read as dots — and a data-driven one leaves
      // them with no answer, so the dashes come out wrong or not at all.
      ...needed.strokes.map(({ style, cap }) =>
        toLayer(
          id(`-stroke-${style}-${cap}`),
          {
            type: 'line',
            source: sourceId,
            filter: [
              'all',
              ['!=', ['geometry-type'], 'Point'],
              ['==', ['get', 'strokeStyle'], style],
              ['==', ['get', 'strokeCap'], cap],
            ],
            layout: { 'line-cap': cap, 'line-join': 'round' },
            paint: {
              'line-color': ['get', 'color'],
              'line-width': ['get', 'strokeWidth'],
              'line-opacity': ['get', 'strokeOpacity'],
              ...(STROKE_DASHES[style]
                ? { 'line-dasharray': STROKE_DASHES[style] }
                : {}),
            },
          },
          true,
        ),
      ),
      // A halo under the selected annotation, so clicking one shows. Only
      // the run holding it needs one.
      ...(selected
        ? [
            toLayer(
              id('-selected'),
              {
                type: 'circle',
                source: sourceId,
                filter: [
                  'all',
                  ['==', ['geometry-type'], 'Point'],
                  ['!=', ['get', 'tool'], 'text'],
                  ['to-boolean', ['get', 'selected']],
                ],
                paint: {
                  'circle-color': ['get', 'color'],
                  'circle-radius': 14,
                  'circle-opacity': 0.25,
                },
              },
              true,
            ),
          ]
        : []),
      // A pin is drawn the way a search result is — the plate, then the glyph
      // inside it — at full size whatever the zoom. Saved places shrink and
      // fade on the way out because the low-zoom question is "where have I
      // saved things"; a pin someone placed on a canvas is answering a
      // different one and has to stay where and what it was put down as.
      //
      // One set of layers per shape *the run's pins actually wear*, filtered
      // on the pin's own `markerShape`. A disc gets a circle plate with a
      // glyph over it; a square or a bare glyph is a single symbol drawing
      // an image that already carries its plate — see
      // `map-marker/marker-layers` for why the two cannot be the same layer.
      ...needed.shapes.flatMap(shape =>
        markerLayers({
          shape,
          id: id(`-pins-${shape}`),
          source: sourceId,
          filter: [
            'all',
            ['==', ['get', 'tool'], 'pin'],
            ['==', ['get', 'markerShape'], shape],
          ],
          plateColor: ['get', 'iconColor'],
          ringColor: MARKER_CONTRAST_COLOR,
          radius: ['get', 'markerSize'],
          image: shape === 'disc' ? PIN_GLYPH_IMAGE : ['get', 'markerImage'],
          // Tracks the plate, so a bigger pin gets a bigger glyph rather
          // than the same one floating in more space. A baked marker scales
          // as a whole, so its ratio is against the size it was baked at
          // rather than against the glyph's share of the plate.
          iconSize: [
            '*',
            shape === 'disc' ? MARKER_ICON_SIZE : 1,
            ['/', ['get', 'markerSize'], MARKER_CIRCLE_RADIUS],
          ],
          iconOpacity: 1,
        }).map(layer => toLayer(layer.id, layer as never, true)),
      ),
      ...(needed.labels
        ? [
            toLayer(
              id('-labels'),
              {
                type: 'symbol',
                source: sourceId,
                filter: [
                  'all',
                  ['!=', ['get', 'label'], ''],
                  ['!', ['in', ['get', 'tool'], TEXT_TOOLS]],
                ],
                layout: {
                  'text-field': ['get', 'label'],
                  'text-size': ['get', 'labelSize'],
                  // A label above the mark anchors by its own bottom edge, and so
                  // on round — the anchor is the opposite of where the text goes.
                  'text-anchor': [
                    'match',
                    ['get', 'labelPosition'],
                    'top',
                    'bottom',
                    'bottom',
                    'top',
                    'left',
                    'right',
                    'right',
                    'left',
                    'center',
                  ],
                  'text-offset': [
                    'match',
                    ['get', 'labelPosition'],
                    'top',
                    ['literal', [0, -1.1]],
                    'bottom',
                    ['literal', [0, 1.1]],
                    'left',
                    ['literal', [-1.1, 0]],
                    'right',
                    ['literal', [1.1, 0]],
                    ['literal', [0, 0]],
                  ],
                  'text-optional': true,
                },
                paint: {
                  'text-color': labels.text,
                  'text-halo-color': labels.halo,
                  'text-halo-width': labels.haloWidth,
                },
              },
              true,
            ),
          ]
        : []),
      ...(needed.notes
        ? [
            toLayer(
              id('-note-anchors'),
              {
                type: 'circle',
                source: sourceId,
                filter: ['==', ['get', 'tool'], 'note'],
                paint: {
                  'circle-color': ['get', 'color'],
                  'circle-radius': 3.5,
                  'circle-stroke-width': 1.5,
                  'circle-stroke-color': '#ffffff',
                },
              },
              true,
            ),
          ]
        : []),
      ...(needed.texts
        ? [textLayer(id('-texts'), sourceId, 'bare')]
        : []),
      ...(needed.plates
        ? [textLayer(id('-text-plates'), sourceId, 'plate')]
        : []),
      ...(needed.notes
        ? [textLayer(id('-notes'), sourceId, 'note')]
        : []),
    ],
  }
}

/**
 * Words on the map: a text mark, bare or on a plate, or a sticky note.
 *
 * Plates are stretchable images fitted around the text, so a card grows with
 * what is written on it. `icon-text-fit-padding` cannot be read from a
 * feature, which is why each kind is its own layer.
 */
function textLayer(
  layerId: string,
  sourceId: string,
  kind: 'bare' | 'plate' | 'note',
) {
  const plated = kind !== 'bare'
  return toLayer(
    layerId,
    {
      type: 'symbol',
      source: sourceId,
      filter: [
        'all',
        ['!=', ['get', 'label'], ''],
        kind === 'note'
          ? ['==', ['get', 'tool'], 'note']
          : [
              'all',
              ['==', ['get', 'tool'], 'text'],
              plated
                ? ['!=', ['get', 'plateImage'], '']
                : ['==', ['get', 'plateImage'], ''],
            ],
      ],
      layout: {
        'text-field': ['get', 'label'],
        'text-size': ['get', 'labelSize'],
        'text-max-width': kind === 'note' ? 14 : 18,
        'text-justify': kind === 'note' ? 'left' : 'center',
        'text-line-height': 1.3,
        // A note hangs above the point it is pinned to; text sits on it.
        'text-anchor': kind === 'note' ? 'bottom-left' : 'center',
        'text-offset': kind === 'note' ? [0.2, -0.9] : [0, 0],
        'text-allow-overlap': true,
        'text-ignore-placement': true,
        ...(plated
          ? {
              'icon-image': ['get', 'plateImage'],
              'icon-text-fit': 'both',
              'icon-text-fit-padding':
                kind === 'note' ? NOTE_PADDING : TEXT_PLATE_PADDING,
              'icon-allow-overlap': true,
              'icon-ignore-placement': true,
              'icon-anchor': kind === 'note' ? 'bottom-left' : 'center',
            }
          : {}),
      },
      paint: {
        'text-color': ['get', 'textColor'],
        // A selected text mark glows with a wash of its own colour, since it
        // has no joints to put handles on.
        'text-halo-color': [
          'case',
          ['to-boolean', ['get', 'selected']],
          SELECTED_GLOW,
          ['get', 'haloColor'],
        ],
        'text-halo-width': [
          'case',
          ['to-boolean', ['get', 'selected']],
          4,
          ['get', 'haloWidth'],
        ],
        'text-halo-blur': ['case', ['to-boolean', ['get', 'selected']], 2, 0],
      },
    },
    true,
  )
}
