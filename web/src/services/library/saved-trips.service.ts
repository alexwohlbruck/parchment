import { createSharedComposable } from '@vueuse/core'
import { api } from '@/lib/api'
import { translate } from '@/lib/i18n'
import { toast } from '@/lib/toast'
import { getSeed } from '@/lib/identity/key-storage'
import {
  decryptTripBody,
  decryptTripMetadata,
  encryptTripBody,
  encryptTripMetadata,
} from '@/lib/identity/library-crypto'
import { useArchiveService } from '@/services/library/archive.service'
import { useAppService } from '@/services/app.service'
import { useAuthStore } from '@/stores/auth.store'
import { useHistoryStore } from '@/stores/history.store'
import { useSavedTripsStore } from '@/stores/library/saved-trips.store'
import type { SavedTrip, SavedTripBody } from '@/types/saved-trip.types'

interface Keys {
  seed: Uint8Array
  userId: string
}

async function requireKeys(userId: string | undefined): Promise<Keys> {
  const seed = await getSeed()
  if (!seed) throw new Error('No identity seed — cannot encrypt trips')
  if (!userId) throw new Error('Not signed in')
  return { seed, userId }
}

/** Opens a trip's envelopes in place; an unreadable one keeps its fields empty. */
function openTrip(trip: SavedTrip, keys: Keys | null): SavedTrip {
  if (!keys) return trip
  const params = { ...keys, tripId: trip.id }
  try {
    if (trip.metadataEncrypted) {
      trip.name = decryptTripMetadata({ ...params, envelope: trip.metadataEncrypted }).name
    }
    if (trip.bodyEncrypted) {
      trip.body = decryptTripBody<SavedTripBody>({ ...params, envelope: trip.bodyEncrypted })
    }
  } catch {
    // wrong seed or tampered envelope
  }
  return trip
}

export const useSavedTripsService = createSharedComposable(() => {
  const store = useSavedTripsStore()
  const authStore = useAuthStore()
  const historyStore = useHistoryStore()
  const archiveService = useArchiveService()
  const t = translate

  function displayName(trip: SavedTrip | null | undefined): string {
    return trip?.name || t('library.entities.trips.untitled')
  }

  async function fetchTrips(): Promise<SavedTrip[]> {
    try {
      const { data } = await api.get<SavedTrip[]>('/library/trips')
      const keys = await requireKeys(authStore.me?.id).catch(() => null)
      const trips = (data ?? []).map(trip => openTrip(trip, keys))
      store.setTrips(trips)
      return trips
    } catch (error) {
      toast.error(t('library.trips.loadFailed'), { cause: error })
      return []
    }
  }

  async function ensureLoaded() {
    if (!store.loaded) await fetchTrips()
  }

  async function replaySave(name: string, body: SavedTripBody): Promise<SavedTrip> {
    const keys = await requireKeys(authStore.me?.id)
    const { data: created } = await api.post<SavedTrip>('/library/trips')
    const params = { ...keys, tripId: created.id }
    const { data } = await api.put<SavedTrip>(`/library/trips/${created.id}`, {
      metadataEncrypted: encryptTripMetadata({ ...params, metadata: { name } }),
      bodyEncrypted: encryptTripBody({ ...params, body }),
    })
    const saved = { ...data, name, body }
    store.upsert(saved)
    return saved
  }

  async function replayDelete(id: string) {
    await api.delete(`/library/trips/${id}`)
    store.remove(id)
  }

  /** Records a save or a delete; undoing either flips it, re-saving under a new id. */
  function recordToggle(id: string, name: string, body: SavedTripBody, saved: boolean) {
    let current = id
    const resave = async () => {
      current = (await replaySave(name, body)).id
    }
    const remove = () => replayDelete(current)
    historyStore.record({
      label: t(saved ? 'history.saved' : 'history.deleted', { name }),
      undoneLabel: t(saved ? 'history.deleted' : 'history.restored', { name }),
      undo: saved ? remove : resave,
      redo: saved ? resave : remove,
    })
  }

  async function saveTrip(name: string, body: SavedTripBody): Promise<SavedTrip | null> {
    try {
      const saved = await replaySave(name, body)
      recordToggle(saved.id, name, body, true)
      return saved
    } catch (error) {
      toast.error(t('library.trips.saveFailed'), { cause: error })
      return null
    }
  }

  async function deleteTrip(id: string): Promise<boolean> {
    const existing = store.getById(id)
    try {
      await replayDelete(id)
      if (existing?.body) recordToggle(id, displayName(existing), existing.body, false)
      return true
    } catch (error) {
      toast.error(t('library.trips.deleteFailed'), { cause: error })
      return false
    }
  }

  async function confirmAndDeleteTrip(id: string): Promise<boolean> {
    const trip = store.getById(id)
    const confirmed = await useAppService().confirm({
      title: t('library.dialog.deleteTrip.title', { name: trip ? displayName(trip) : '' }),
      description: t('library.dialog.deleteTrip.description'),
      continueText: t('general.delete'),
      cancelText: t('general.cancel'),
      destructive: true,
    })
    return confirmed && deleteTrip(id)
  }

  async function renameTrip(id: string, name: string): Promise<boolean> {
    const existing = store.getById(id)
    if (!existing) return false
    try {
      const keys = await requireKeys(authStore.me?.id)
      const { data } = await api.put<SavedTrip>(`/library/trips/${id}`, {
        metadataEncrypted: encryptTripMetadata({ ...keys, tripId: id, metadata: { name } }),
      })
      store.upsert({ ...data, name, body: existing.body })
      return true
    } catch (error) {
      toast.error(t('library.trips.saveFailed'), { cause: error })
      return false
    }
  }

  function setArchived(id: string, archived: boolean) {
    return archiveService.setArchived(
      {
        id,
        path: `/library/trips/${id}`,
        read: () => store.getById(id)?.archivedAt,
        write: archivedAt => {
          const trip = store.getById(id)
          if (trip) store.upsert({ ...trip, archivedAt })
        },
      },
      archived,
    )
  }

  return {
    displayName,
    fetchTrips,
    ensureLoaded,
    saveTrip,
    deleteTrip,
    confirmAndDeleteTrip,
    renameTrip,
    setArchived,
  }
})
