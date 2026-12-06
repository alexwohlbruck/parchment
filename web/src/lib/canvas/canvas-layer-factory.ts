import { newCanvasId } from '@/lib/canvas/canvas-body'
import type { DataSourceDefinition } from '@/lib/canvas/data-source-catalogue'
import {
  countGeometries,
  defaultStyleFor,
  inferRender,
} from '@/lib/canvas/data-presets'
import { autoDataStyle } from '@/lib/canvas/data-style/data-style-builders'
import type {
  CanvasDataLayer,
  CanvasDataOrigin,
  CanvasLayer,
} from '@/types/canvas.types'

/**
 * A source from the global library becomes a layer on this canvas: tiled
 * sources as a style layer, GeoJSON as a data layer pointed at the URL rather
 * than inlining it — some of these datasets are tens of megabytes.
 */
export function librarySourceLayer(source: DataSourceDefinition): CanvasLayer {
  if (source.layer.type === 'style') {
    return {
      id: newCanvasId('cl'),
      kind: 'style',
      name: source.name,
      visible: true,
      configuration: { ...source.layer.configuration },
    }
  }

  return {
    id: newCanvasId('cl'),
    kind: 'data',
    name: source.name,
    visible: true,
    render: source.layer.render,
    url: source.layer.url,
    data: { type: 'FeatureCollection', features: [] },
    origin: { format: 'geojson', filename: source.provider },
    style: defaultStyleFor(source.layer.render),
  }
}

export function importedDataLayer(
  name: string,
  collection: CanvasDataLayer['data'],
  format: string,
): CanvasLayer {
  const render = inferRender(countGeometries(collection))
  return {
    id: newCanvasId('cl'),
    kind: 'data',
    name,
    visible: true,
    render,
    data: collection,
    origin: { format: format as CanvasDataOrigin['format'] },
    style: autoDataStyle(collection.features, render, defaultStyleFor(render)),
  }
}
