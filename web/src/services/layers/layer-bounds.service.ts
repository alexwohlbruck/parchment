import * as turf from '@turf/turf'
import {
  boundsOfGeoJson,
  fromBbox,
  type LayerBounds,
} from '@/lib/layers/editor/bounds'
import { draftToSourceSpec, type SourceDraft } from '@/lib/layers/editor/draft'

async function fetchJson(url: string, signal?: AbortSignal): Promise<unknown> {
  const response = await fetch(url, { signal })
  if (!response.ok) throw new Error(`${response.status}`)
  return await response.json()
}

/**
 * The area a style-spec source covers, or null when it can't be determined.
 * Never throws — the caller only wants to know whether to move the camera.
 *
 * Takes the spec rather than the editor's draft so canvas layers, which store
 * a finished spec, can use the same path.
 */
export async function resolveSpecBounds(
  spec: Record<string, unknown>,
  signal?: AbortSignal,
): Promise<LayerBounds | null> {
  // An explicit `bounds` wins: it's what the author declared, and TileJSON
  // fields are frequently copied onto the source itself.
  const declared = fromBbox(spec.bounds as number[] | undefined)
  if (declared) return declared

  try {
    if (spec.type === 'geojson') {
      const data = spec.data
      if (typeof data === 'string') {
        return data.trim() ? boundsOfGeoJson(await fetchJson(data, signal)) : null
      }
      return data ? boundsOfGeoJson(data) : null
    }

    if (spec.type === 'image') {
      const corners = spec.coordinates as number[][] | undefined
      if (!corners?.length) return null
      return fromBbox(turf.bbox(turf.points(corners) as never) as number[])
    }

    // Tiled sources only know where they are if they came with a TileJSON.
    // Bare `{z}/{x}/{y}` templates say nothing, and that's fine.
    if (typeof spec.url === 'string' && spec.url.trim()) {
      const tilejson = (await fetchJson(spec.url, signal)) as { bounds?: number[] }
      return fromBbox(tilejson?.bounds)
    }
  } catch {
    // Unreachable URL, CORS, malformed document — all just mean "don't move".
    return null
  }

  return null
}

/** The same, for a draft in the editor. */
export function resolveSourceBounds(
  source: SourceDraft,
  signal?: AbortSignal,
): Promise<LayerBounds | null> {
  return resolveSpecBounds(draftToSourceSpec(source), signal)
}
