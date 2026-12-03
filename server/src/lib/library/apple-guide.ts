/**
 * Apple's web page for a shared guide embeds the guide as JSON in
 * `<script id="shell-props">`. Apple doesn't document it, so anything
 * unexpected throws rather than importing half a guide.
 */

export interface GuidePlace {
  muid: string
  name: string
  lat: number
  lng: number
  address: string | null
}

export interface AppleGuide {
  name: string | null
  places: GuidePlace[]
}

export class AppleGuideError extends Error {}

const GUIDE_HOSTS = ['maps.apple', 'maps.apple.com', 'guides.apple.com', 'collections.apple.com']

export function isAppleGuideHost(url: URL): boolean {
  return url.protocol === 'https:' && GUIDE_HOSTS.includes(url.hostname)
}

interface Component {
  type: string
  value?: Record<string, any>[]
}

interface CachedPlace {
  mapsId?: { shardedId?: { center?: { lat: number; lng: number } } }
  component?: Component[]
}

interface ShellState {
  cards?: { opts?: { collection?: { name?: string; places?: { muid: string }[] } } }[]
  placeCache?: Record<string, CachedPlace>
  annotationsCache?: Record<string, { title?: string; center?: [number, number] }>
}

function shellState(html: string): ShellState {
  const json = html.match(/<script id="shell-props" type="application\/json">([\s\S]*?)<\/script>/)?.[1]
  if (!json) throw new AppleGuideError('No guide data on the page')
  try {
    return JSON.parse(json).initialState ?? {}
  } catch {
    throw new AppleGuideError('Unreadable guide data')
  }
}

function componentValue(place: CachedPlace | undefined, type: string): Record<string, any> | undefined {
  return place?.component?.find((component) => component.type === type)?.value?.[0]
}

function guidePlace(muid: string, state: ShellState): GuidePlace | null {
  const cached = state.placeCache?.[muid]
  const annotation = state.annotationsCache?.[muid]
  const entityName: { stringValue?: string }[] | undefined = componentValue(cached, 'COMPONENT_TYPE_ENTITY')?.entity?.name
  const name = entityName?.[0]?.stringValue ?? annotation?.title
  const center =
    cached?.mapsId?.shardedId?.center ??
    (annotation?.center ? { lat: annotation.center[0], lng: annotation.center[1] } : undefined)
  if (!name || !center) return null
  const lines: string[] | undefined = componentValue(cached, 'COMPONENT_TYPE_ADDRESS_OBJECT')?.addressObject?.formattedAddressLines
  return { muid, name, lat: center.lat, lng: center.lng, address: lines?.filter(Boolean).join(', ') || null }
}

export function readGuidePage(html: string): AppleGuide {
  const state = shellState(html)
  const collection = state.cards?.find((card) => card.opts?.collection)?.opts?.collection
  if (!collection?.places?.length) throw new AppleGuideError('No places in the guide')
  const places = collection.places.flatMap(({ muid }) => guidePlace(muid, state) ?? [])
  if (places.length === 0) throw new AppleGuideError('No places in the guide')
  return { name: collection.name?.trim() || null, places }
}
