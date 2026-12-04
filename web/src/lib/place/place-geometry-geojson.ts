import type { Place } from '@/types/place.types'
import { EMPTY_PLACE_POLYGON_GEOJSON } from '@/lib/layers/core-layers'

/** Ensure a coordinate ring is closed (first point == last point) */
export function closeRing(coords: number[][]): number[][] {
  if (coords.length < 2) return coords
  const first = coords[0]
  const last = coords[coords.length - 1]
  if (first[0] !== last[0] || first[1] !== last[1]) {
    coords.push([...first])
  }
  return coords
}

export function createGeometryGeoJSON(place: Partial<Place>) {
  const geometry = place.geometry?.value
  if (!geometry) {
    return EMPTY_PLACE_POLYGON_GEOJSON
  }

  let geoJSONGeometry: any = null

  switch (geometry.type) {
    case 'linestring':
      if (geometry.nodes && geometry.nodes.length > 0) {
        const coordinates = geometry.nodes.map(node => [node.lng, node.lat])
        geoJSONGeometry = {
          type: 'LineString',
          coordinates,
        }
      }
      break

    case 'polygon':
      if (geometry.rings && geometry.rings.length > 0) {
        // Use rings (supports holes): first ring is exterior, subsequent are holes
        geoJSONGeometry = {
          type: 'Polygon',
          coordinates: geometry.rings.map(ring =>
            closeRing(ring.map(node => [node.lng, node.lat])),
          ),
        }
      } else if (geometry.nodes && geometry.nodes.length > 0) {
        // Fallback to nodes (exterior ring only, for backwards compat)
        geoJSONGeometry = {
          type: 'Polygon',
          coordinates: [
            closeRing(geometry.nodes.map(node => [node.lng, node.lat])),
          ],
        }
      }
      break

    case 'multipolygon':
      if (geometry.polygons && geometry.polygons.length > 0) {
        // Each polygon is an array of rings (first is exterior, subsequent are holes)
        const allPolygons = geometry.polygons.map(polygonRings => {
          if (
            Array.isArray(polygonRings[0]) &&
            polygonRings[0].length > 0 &&
            typeof polygonRings[0][0] === 'object' &&
            'lat' in polygonRings[0][0]
          ) {
            // New format: array of rings, each ring is Coordinates[]
            return (polygonRings as any[]).map((ring: any[]) =>
              closeRing(ring.map((node: any) => [node.lng, node.lat])),
            )
          } else {
            // Legacy flat format: single ring of Coordinates
            return [
              closeRing(
                (polygonRings as any[]).map((node: any) => [
                  node.lng,
                  node.lat,
                ]),
              ),
            ]
          }
        })

        geoJSONGeometry = {
          type: 'MultiPolygon',
          coordinates: allPolygons,
        }
      }
      break

    default:
      // Point or unsupported geometry - return empty
      return EMPTY_PLACE_POLYGON_GEOJSON
  }

  if (!geoJSONGeometry) {
    return EMPTY_PLACE_POLYGON_GEOJSON
  }

  return {
    type: 'FeatureCollection' as const,
    features: [
      {
        type: 'Feature' as const,
        properties: {
          id: place.id,
          name: place.name?.value || '',
          placeType: place.placeType?.value || '',
          geometryType: geometry.type,
        },
        geometry: geoJSONGeometry,
      },
    ],
  }
}
