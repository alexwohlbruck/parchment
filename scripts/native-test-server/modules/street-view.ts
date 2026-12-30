import type { StreetImageryPreview } from '../../../server/src/types/place-widget.types'
import { get, type Context, type Route } from '../router'

/**
 * Street view: `/places/street-imagery` as the server answers it, and a stand-in
 * for Mapillary's Graph API and CDN under `/__mapillary/`, which the apps reach
 * with `-mapillary-graph <origin>/__mapillary/graph` (iOS) or
 * `--es mapillary-graph …` (Android). Ids the fixture doesn't know, such as a
 * photo dot from production's coverage tiles, answer as the first panorama.
 */

const ASSETS = new URL('../assets/street-view/', import.meta.url)
const CAPTURED_AT = Date.UTC(2025, 4, 17, 15, 30)

interface FixtureImage {
  id: string
  sequence: string
  lat: number
  lng: number
  compass: number
  kind: 'pano' | 'photo'
}

/** Uptown beside Discovery Place Science, and NoDa beside Amelie's. */
const IMAGES: FixtureImage[] = [
  { id: '900000000000001', sequence: 'seq-uptown', lat: 35.22935, lng: -80.84110, compass: 45, kind: 'pano' },
  { id: '900000000000002', sequence: 'seq-uptown', lat: 35.22950, lng: -80.84092, compass: 45, kind: 'pano' },
  { id: '900000000000003', sequence: 'seq-uptown', lat: 35.22965, lng: -80.84074, compass: 45, kind: 'photo' },
  { id: '900000000000011', sequence: 'seq-noda', lat: 35.25150, lng: -80.80810, compass: 0, kind: 'pano' },
  { id: '900000000000012', sequence: 'seq-noda', lat: 35.25168, lng: -80.80805, compass: 0, kind: 'pano' },
]

const imageById = (id: string) => IMAGES.find((image) => image.id === id) ?? { ...IMAGES[0], id }

function metres(a: { lat: number; lng: number }, b: { lat: number; lng: number }) {
  const rad = Math.PI / 180
  const x = (b.lng - a.lng) * rad * Math.cos(((a.lat + b.lat) / 2) * rad)
  const y = (b.lat - a.lat) * rad
  return Math.hypot(x, y) * 6_371_000
}

const assetUrl = (origin: string, kind: FixtureImage['kind']) => `${origin}/__mapillary/images/${kind}.jpg`

function graphImage(image: FixtureImage, origin: string) {
  const point = { type: 'Point', coordinates: [image.lng, image.lat] }
  const pano = image.kind === 'pano'
  const url = assetUrl(origin, image.kind)
  return {
    id: image.id,
    camera_type: pano ? 'spherical' : 'perspective',
    camera_parameters: pano ? [] : [0.85, 0, 0],
    width: pano ? 4096 : 2048,
    height: pano ? 2048 : 1536,
    compass_angle: image.compass,
    computed_compass_angle: image.compass,
    geometry: point,
    computed_geometry: point,
    captured_at: CAPTURED_AT,
    creator: { id: '1', username: 'magellan' },
    sequence: image.sequence,
    is_pano: pano,
    thumb_1024_url: url,
    thumb_2048_url: url,
    thumb_original_url: url,
  }
}

function nearest(point: { lat: number; lng: number }, radius: number) {
  return IMAGES.map((image) => ({ image, distance: metres(point, image) }))
    .filter(({ distance }) => distance <= radius)
    .sort((a, b) => a.distance - b.distance)
}

function preview({ query, origin }: Context): { preview: StreetImageryPreview | null } {
  const point = { lat: Number(query.get('lat')), lng: Number(query.get('lng')) }
  const hit = nearest(point, 50)[0]
  if (!hit) return { preview: null }
  const { image, distance } = hit
  return {
    preview: {
      imageId: image.id,
      thumbUrl: assetUrl(origin, image.kind),
      isPano: image.kind === 'pano',
      capturedAt: CAPTURED_AT,
      compassAngle: image.compass,
      lat: image.lat,
      lng: image.lng,
      distanceMeters: Math.round(distance),
    },
  }
}

function asset({ params }: Context) {
  const kind = params.file.replace(/\.jpg$/, '')
  if (kind !== 'pano' && kind !== 'photo') return new Response('not found', { status: 404 })
  return new Response(Bun.file(new URL(`${kind}.jpg`, ASSETS)), { headers: { 'content-type': 'image/jpeg' } })
}

export const routes: Route[] = [
  get('/places/street-imagery', preview),
  get('/__mapillary/images/:file', asset),
  get('/__mapillary/graph/image_ids', ({ query }) => ({
    data: IMAGES.filter((image) => image.sequence === query.get('sequence_id')).map(({ id }) => ({ id })),
  })),
  get('/__mapillary/graph/images', ({ query, origin }) => ({
    data: nearest({ lat: Number(query.get('lat')), lng: Number(query.get('lng')) }, Number(query.get('radius') ?? 30))
      .map(({ image }) => graphImage(image, origin)),
  })),
  get('/__mapillary/graph/:id', ({ params, origin }) => graphImage(imageById(params.id), origin)),
]
