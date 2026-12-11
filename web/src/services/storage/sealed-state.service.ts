import { watch, type Ref, type WatchSource } from 'vue'
import { readSealed, removeSealed, writeSealed } from '@/services/storage/local-vault.service'

export interface SealedStateOptions<T> {
  storageKey: string
  state: Ref<T>
  userId: WatchSource<string | null | undefined>
  isEmpty: (value: T) => boolean
  revive?: (stored: T) => T
  /** Combines the stored value with changes made before it finished loading. */
  merge: (stored: T, current: T) => T
  onLoad?: () => void
}

/** Keep a store's ref sealed in localStorage for the signed-in account, loading it when the account opens. */
export function persistSealed<T>(options: SealedStateOptions<T>): void {
  const { storageKey, state } = options
  let loadedFor: string | null = null
  let touchedBeforeLoad = false
  let loadRun = 0

  function persist(value: T) {
    if (!loadedFor) return
    if (options.isEmpty(value)) removeSealed(storageKey)
    else void writeSealed(loadedFor, storageKey, value)
  }

  async function load(userId: string) {
    const run = ++loadRun
    loadedFor = null
    touchedBeforeLoad = false
    const sealed = await readSealed<T>(userId, storageKey)
    if (run !== loadRun) return
    if (sealed !== null) {
      const stored = options.revive ? options.revive(sealed) : sealed
      state.value = touchedBeforeLoad ? options.merge(stored, state.value) : stored
    }
    loadedFor = userId
    persist(state.value)
    options.onLoad?.()
  }

  watch(
    options.userId,
    userId => {
      if (userId) void load(userId)
      else {
        loadRun++
        loadedFor = null
      }
    },
    { immediate: true },
  )

  watch(
    state,
    value => {
      if (loadedFor) persist(value)
      else touchedBeforeLoad = true
    },
    { deep: true },
  )
}
