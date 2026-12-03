import { parseDelimited } from '@/lib/geo-file/geo-read'
import { readGoogleMapsUrl } from './google-maps-url'
import type { ImportEntry, ImportList, ImportSource, LabeledEntry } from './import.types'

/** A file pulled out of a Takeout archive, or picked on its own. */
export interface TakeoutFile {
  path: string
  text: string
}

interface TakeoutFeature {
  geometry?: { coordinates?: number[] }
  properties?: Record<string, unknown>
}

function fileName(path: string): string {
  return path.split('/').pop() ?? path
}

function withoutExtension(name: string): string {
  return name.replace(/\.[^.]+$/, '')
}

function placeFromLink(link: string | undefined): Pick<ImportEntry, 'googleCid' | 'lat' | 'lng' | 'pin'> {
  const { cid, lat, lng } = link ? readGoogleMapsUrl(link) : {}
  if (cid) return { googleCid: cid }
  return lat != null && lng != null ? { lat, lng, pin: true } : {}
}

function text(value: unknown): string | undefined {
  return typeof value === 'string' && value.trim() ? value.trim() : undefined
}

/** A saved list, `Saved/<list name>.csv` with Title, Note and URL columns. */
function readListCsv(file: TakeoutFile): ImportList | null {
  const rows = parseDelimited(file.text.replace(/^﻿/, ''))
  const header = rows[0]?.map(cell => cell.trim().toLowerCase()) ?? []
  const title = header.indexOf('title')
  const url = header.indexOf('url')
  if (title < 0 || url < 0) return null
  const note = header.indexOf('note')

  const key = file.path
  const entries = rows.slice(1).flatMap((row, index): ImportEntry[] => {
    const name = text(row[title])
    const link = text(row[url])
    if (!name && !link) return []
    return [{
      key: `${key}#${index}`,
      name: name ?? '',
      note: note >= 0 ? text(row[note]) : undefined,
      ...placeFromLink(link),
    }]
  })
  return { key, name: withoutExtension(fileName(file.path)), kind: 'list', entries }
}

function pointOf(feature: TakeoutFeature): { lat: number; lng: number } | null {
  const [lng, lat] = feature.geometry?.coordinates ?? []
  if (typeof lat !== 'number' || typeof lng !== 'number') return null
  // Takeout writes 0,0 for a starred place it has no position for.
  return lat === 0 && lng === 0 ? null : { lat, lng }
}

/** One starred place, in the current `location` shape or the older `Location` one. */
function readStarred(feature: TakeoutFeature, key: string): ImportEntry | null {
  const props = feature.properties ?? {}
  const location = (props.location ?? props.Location ?? {}) as Record<string, unknown>
  const link = text(props.google_maps_url) ?? text(props['Google Maps URL'])
  const name = text(location.name) ?? text(location['Business Name']) ?? text(props.Title) ?? text(location.address) ?? text(location.Address)
  if (!name && !link) return null
  return {
    key,
    name: name ?? '',
    address: text(location.address) ?? text(location.Address),
    note: text(props.Comment),
    ...placeFromLink(link),
    ...pointOf(feature),
  }
}

function labelOf(name: string): LabeledEntry['label'] {
  const lower = name.toLowerCase()
  return lower === 'home' ? 'home' : lower === 'work' ? 'work' : 'custom'
}

function isReview(props: Record<string, unknown>): boolean {
  return 'five_star_rating_published' in props || 'review_text_published' in props || 'questions' in props
}

function readFeatureCollection(file: TakeoutFile, source: ImportSource) {
  let parsed: { type?: string; features?: TakeoutFeature[] }
  try {
    parsed = JSON.parse(file.text)
  } catch {
    return
  }
  if (parsed?.type !== 'FeatureCollection' || !Array.isArray(parsed.features)) return
  const features = parsed.features.filter(feature => !isReview(feature.properties ?? {}))
  if (features.length === 0) return

  const labeled = features.every(f => !f.properties?.google_maps_url && text(f.properties?.name) && text(f.properties?.address))
  if (labeled) {
    features.forEach((feature, index) => {
      const point = pointOf(feature)
      const name = text(feature.properties?.name)!
      if (point) source.labeled.push({ key: `${file.path}#${index}`, name, label: labelOf(name), address: text(feature.properties?.address), ...point })
    })
    return
  }

  const entries = features.flatMap((feature, index) => readStarred(feature, `${file.path}#${index}`) ?? [])
  if (entries.length) source.lists.push({ key: file.path, name: '', kind: 'starred', entries })
}

/** Reads saved lists, starred places and labeled places from Takeout files, ignoring anything else. */
export function readGoogleTakeout(files: TakeoutFile[]): ImportSource {
  const source: ImportSource = { lists: [], labeled: [] }
  for (const file of files) {
    const name = fileName(file.path).toLowerCase()
    if (name.endsWith('.csv')) {
      const list = readListCsv(file)
      if (list?.entries.length) source.lists.push(list)
    } else if (name.endsWith('.json')) {
      readFeatureCollection(file, source)
    }
  }
  return source
}
