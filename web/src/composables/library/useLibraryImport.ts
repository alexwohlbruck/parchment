import { computed, ref, shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { api } from '@/lib/api'
import { closestThemeColor } from '@/lib/color/theme-color'
import { toLngLat } from '@/lib/geo/lng-lat'
import { isSamePlace } from '@/lib/library/external-ids'
import { readGoogleTakeout } from '@/lib/library/import/google-takeout'
import { readTakeoutFiles } from '@/lib/library/import/takeout-files'
import {
  countList,
  listOrder,
  placedCenter,
  resolveOrder,
  searchAnchors,
  type LatLng,
  type ResolvedByKey,
} from '@/lib/library/import/import-review'
import type { ImportEntry, ImportList, ImportedPlace, LabeledEntry, ResolvedCandidate } from '@/lib/library/import/import.types'
import {
  NOTE_BATCH,
  RESOLVE_BATCH,
  noteImportedPlaces,
  readAppleGuide,
  resolveImportBatch,
  type ImportNoteOutcome,
} from '@/services/library/import.service'
import { useCollectionsService } from '@/services/library/collections.service'
import { useBookmarksService } from '@/services/library/bookmarks.service'
import { useCollectionsStore } from '@/stores/library/collections.store'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { useCategoryPaletteStore } from '@/stores/place/category-palette.store'
import { useThemeStore } from '@/stores/theme.store'
import { useAuthStore } from '@/stores/auth.store'
import { useMapStore } from '@/stores/map/map.store'
import type { Bookmark, Collection, CollectionScheme, CreateBookmarkParams } from '@/types/library.types'

export type ImportStep = 'pick' | 'reading' | 'review' | 'saving' | 'done'
export type ImportFailure = 'empty' | 'unreadable' | 'badLink' | 'failed'

export interface UnmappedPlace {
  key: string
  name: string
  lat: number
  lng: number
}

export interface ImportResult {
  lists: number
  places: number
  alreadySaved: number
  notFound: number
  frequents: number
}

/** Most notes one import may leave, so a big import can't flood an area. */
export const MAX_IMPORT_NOTES = NOTE_BATCH
const ANCHOR_SAMPLE = 5

/** Reads saved places from Google Takeout or an Apple Maps guide link, then saves them as collections. */
export function useLibraryImport() {
  const { t } = useI18n()
  const collectionsService = useCollectionsService()
  const bookmarksService = useBookmarksService()
  const collectionsStore = useCollectionsStore()
  const bookmarksStore = useBookmarksStore()
  const categoryPaletteStore = useCategoryPaletteStore()
  const themeStore = useThemeStore()
  const authStore = useAuthStore()
  const mapStore = useMapStore()

  const step = ref<ImportStep>('pick')
  const failure = ref<ImportFailure | null>(null)
  const progress = ref({ done: 0, total: 0 })
  const lists = shallowRef<ImportList[]>([])
  const labeled = shallowRef<LabeledEntry[]>([])
  const resolved = shallowRef<ResolvedByKey>({})
  const selectedLists = ref<string[]>([])
  const scheme = ref<CollectionScheme>('server-key')
  const result = shallowRef<ImportResult | null>(null)
  const unmapped = shallowRef<UnmappedPlace[]>([])
  const noteOutcomes = shallowRef<ImportNoteOutcome[] | null>(null)
  const notingPlaces = ref(false)

  const counts = computed(() => Object.fromEntries(lists.value.map(list => [list.key, countList(list, resolved.value)])))

  function listName(list: ImportList): string {
    if (list.kind === 'starred') return t('libraryImport.starred')
    return list.name || t('libraryImport.guide')
  }

  function reset() {
    step.value = 'pick'
    failure.value = null
    lists.value = []
    labeled.value = []
    resolved.value = {}
    result.value = null
    unmapped.value = []
    noteOutcomes.value = null
  }

  function mapCenter(): LatLng {
    const { lat, lng } = toLngLat(mapStore.mapCamera.center)
    return { lat, lng }
  }

  /** Tries a few of the list's names around each anchor and keeps the one that finds the most. */
  async function pickAnchor(batch: ImportEntry[], everything: ImportEntry[]): Promise<{ near: LatLng; answers: ResolvedCandidate[] }> {
    const sample = batch.slice(0, ANCHOR_SAMPLE)
    let best: { near: LatLng; answers: ResolvedCandidate[]; found: number } | null = null
    for (const near of searchAnchors(everything, resolved.value, mapCenter())) {
      const answers = await resolveImportBatch(sample, near)
      const found = answers.filter(answer => answer.status !== 'missing').length
      if (!best || found > best.found) best = { near, answers, found }
      if (found === sample.length) break
    }
    const rest = batch.slice(ANCHOR_SAMPLE)
    return { near: best!.near, answers: [...best!.answers, ...(rest.length ? await resolveImportBatch(rest, best!.near) : [])] }
  }

  async function resolveLists() {
    progress.value = { done: 0, total: lists.value.reduce((sum, list) => sum + list.entries.length, 0) }
    const everything = lists.value.flatMap(list => list.entries)
    for (const list of listOrder(lists.value)) {
      const entries = resolveOrder(list)
      let anchor: LatLng | undefined
      for (let i = 0; i < entries.length; i += RESOLVE_BATCH) {
        const batch = entries.slice(i, i + RESOLVE_BATCH)
        const near = placedCenter(list.entries, resolved.value) ?? anchor
        let answers: ResolvedCandidate[]
        if (near || batch.some(entry => entry.lat != null)) {
          answers = await resolveImportBatch(batch, near ?? mapCenter())
        } else {
          const picked = await pickAnchor(batch, everything)
          anchor = picked.near
          answers = picked.answers
        }
        resolved.value = { ...resolved.value, ...Object.fromEntries(answers.map(answer => [answer.key, answer])) }
        progress.value = { ...progress.value, done: progress.value.done + batch.length }
      }
    }
  }

  function showReview() {
    selectedLists.value = lists.value.map(list => list.key)
    step.value = 'review'
  }

  async function importGoogleTakeout(files: File[]) {
    reset()
    step.value = 'reading'
    try {
      const source = readGoogleTakeout(await readTakeoutFiles(files))
      if (source.lists.length === 0 && source.labeled.length === 0) {
        failure.value = 'empty'
        step.value = 'pick'
        return
      }
      lists.value = source.lists
      labeled.value = source.labeled
      await resolveLists()
      showReview()
    } catch (error) {
      console.error('Google Takeout import failed', error)
      failure.value = 'unreadable'
      step.value = 'pick'
    }
  }

  async function importAppleGuide(url: string) {
    reset()
    step.value = 'reading'
    progress.value = { done: 0, total: 0 }
    try {
      const guide = await readAppleGuide(url)
      const key = `apple:${url}`
      lists.value = [{
        key,
        name: guide.name ?? '',
        kind: 'guide',
        entries: guide.places.map(place => ({ key: place.key, name: place.place?.name ?? '' })),
      }]
      resolved.value = Object.fromEntries(guide.places.map(place => [place.key, place]))
      showReview()
    } catch (error) {
      const status = (error as { response?: { status?: number } }).response?.status
      failure.value = status === 400 ? 'badLink' : 'failed'
      step.value = 'pick'
    }
  }

  function bookmarkFields(place: ImportedPlace): CreateBookmarkParams {
    const color = place.category ? categoryPaletteStore.getCategoryColor(place.category, themeStore.isDark) : null
    return {
      externalIds: place.externalIds,
      name: place.name,
      address: place.address ?? undefined,
      lat: place.lat,
      lng: place.lng,
      icon: place.icon,
      iconPack: place.iconPack,
      iconColor: closestThemeColor(color),
    }
  }

  /** The user's own collection with this name, so importing the same export twice adds to it. */
  function ownCollectionNamed(name: string): Collection | undefined {
    const wanted = name.trim().toLowerCase()
    return collectionsStore.collections.find(
      collection => collection.userId === authStore.me?.id && collection.name?.trim().toLowerCase() === wanted,
    ) as Collection | undefined
  }

  async function targetCollection(list: ImportList): Promise<Collection | null> {
    const name = listName(list)
    return ownCollectionNamed(name) ?? (await collectionsService.createCollection({
      name,
      scheme: scheme.value,
    }))
  }

  /** Adds the place to a collection, reusing the user's bookmark for it when they already saved it elsewhere. */
  async function fileBookmark(fields: CreateBookmarkParams, collectionId: string): Promise<Bookmark> {
    const saved = bookmarksStore.bookmarks.find(
      bookmark =>
        !bookmark.frequentType &&
        Array.isArray(bookmark.collectionIds) &&
        isSamePlace(fields.externalIds, bookmark.externalIds as Record<string, string>),
    )
    if (saved) {
      const collectionIds = [...saved.collectionIds!, collectionId]
      const { data } = await api.put<Bookmark>(`/library/bookmarks/${saved.id}`, { collectionIds })
      bookmarksStore.updateBookmark(saved.id, { ...data, collectionIds })
      return { ...data, collectionIds }
    }
    const { data } = await api.post<Bookmark>('/library/bookmarks', { ...fields, collectionIds: [collectionId] })
    bookmarksStore.addBookmark(data)
    return data
  }

  async function saveList(list: ImportList): Promise<{ saved: number; alreadySaved: number }> {
    const places = list.entries.flatMap(entry => resolved.value[entry.key]?.place ?? [])
    if (places.length === 0) return { saved: 0, alreadySaved: 0 }
    const collection = await targetCollection(list)
    if (!collection) throw new Error(`Couldn't create a collection for ${list.name}`)
    const isPrivate = collection.scheme === 'user-e2ee'
    const existing: Bookmark[] = isPrivate ? [] : [...(collectionsStore.getCollectionById(collection.id)?.bookmarks ?? [])]
    let saved = 0
    for (const place of places) {
      const fields = bookmarkFields(place)
      if (isPrivate) {
        if (await bookmarksService.saveToPrivateCollection(collection, fields)) saved++
        continue
      }
      if (existing.some(bookmark => isSamePlace(fields.externalIds, bookmark.externalIds as Record<string, string>))) continue
      existing.push(await fileBookmark(fields, collection.id))
      saved++
    }
    return { saved, alreadySaved: places.length - saved }
  }

  /** Home and Work only when none is set yet; other labels unless one by that name exists. */
  async function saveFrequents(): Promise<number> {
    let saved = 0
    for (const entry of labeled.value) {
      if (entry.lat == null || entry.lng == null) continue
      const taken = bookmarksStore.bookmarks.some(bookmark =>
        entry.label === 'custom'
          ? bookmark.frequentType === 'custom' && bookmark.name.toLowerCase() === entry.name.toLowerCase()
          : bookmark.frequentType === entry.label,
      )
      if (taken) continue
      await api.post('/library/bookmarks', {
        externalIds: { coords: `${entry.lat.toFixed(6)}/${entry.lng.toFixed(6)}` },
        name: entry.name,
        address: entry.address,
        lat: entry.lat,
        lng: entry.lng,
        frequentType: entry.label,
        collectionIds: [],
      })
      saved++
    }
    return saved
  }

  async function save() {
    step.value = 'saving'
    const chosen = lists.value.filter(list => selectedLists.value.includes(list.key))
    progress.value = { done: 0, total: chosen.length }
    const totals: ImportResult = { lists: 0, places: 0, alreadySaved: 0, notFound: 0, frequents: 0 }
    try {
      for (const list of chosen) {
        const { saved, alreadySaved } = await saveList(list)
        if (saved) totals.lists++
        totals.places += saved
        totals.alreadySaved += alreadySaved
        totals.notFound += counts.value[list.key].missing
        progress.value = { ...progress.value, done: progress.value.done + 1 }
      }
      totals.frequents = await saveFrequents()
    } catch (error) {
      console.error('Saving imported places failed', error)
      failure.value = 'failed'
    } finally {
      await Promise.all([bookmarksService.fetchBookmarks(), collectionsService.fetchCollections()])
    }
    result.value = totals
    unmapped.value = chosen.flatMap(list =>
      list.entries.flatMap(entry => {
        const answer = resolved.value[entry.key]
        return answer?.status === 'located' && answer.place && !entry.pin
          ? [{ key: entry.key, name: answer.place.name, lat: answer.place.lat, lng: answer.place.lng }]
          : []
      }),
    )
    step.value = 'done'
  }

  async function leaveNotes(places: UnmappedPlace[]) {
    notingPlaces.value = true
    try {
      noteOutcomes.value = await noteImportedPlaces(places.slice(0, MAX_IMPORT_NOTES).map(({ name, lat, lng }) => ({ name, lat, lng })))
    } catch (error) {
      console.error('Leaving notes for imported places failed', error)
      noteOutcomes.value = places.map(() => 'failed')
    } finally {
      notingPlaces.value = false
    }
  }

  return {
    step,
    failure,
    progress,
    lists,
    labeled,
    resolved,
    counts,
    selectedLists,
    scheme,
    result,
    unmapped,
    noteOutcomes,
    notingPlaces,
    listName,
    importGoogleTakeout,
    importAppleGuide,
    save,
    leaveNotes,
    reset,
  }
}
