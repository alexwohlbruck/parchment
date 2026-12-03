import { ref, computed, shallowRef } from 'vue'
import { defineStore } from 'pinia'
import axios from 'axios'
import {
  fetchLocationHistory,
  MissingDawarichConfigError,
} from '@/services/timeline.service'
import {
  type TimelineRange,
  cacheKey,
  dayRange,
  statsRangeFor,
} from '@/lib/timeline/timeline-range'
import type {
  LocationHistory,
  LocationHistoryEntry,
} from '@server/types/location-history.types'

const CACHE_LIMIT = 8

export const useTimelineStore = defineStore('timeline', () => {
  // ── State ─────────────────────────────────────────────────────────────────
  const range = ref<TimelineRange>(dayRange(new Date()))
  const data = shallowRef<LocationHistory | null>(null)
  const loading = ref(false)
  const error = ref<string | null>(null)

  const cache = new Map<string, LocationHistory>()
  let activeController: AbortController | null = null

  // ── Computed ──────────────────────────────────────────────────────────────
  const entries = computed<LocationHistoryEntry[]>(
    () => data.value?.entries ?? [],
  )
  const dailyStats = computed(() => data.value?.dailyStats ?? [])

  // ── Actions ───────────────────────────────────────────────────────────────
  function setRange(next: TimelineRange) {
    range.value = next
    void load()
  }

  function setDay(date: Date) {
    setRange(dayRange(date))
  }

  async function load(): Promise<void> {
    error.value = null

    const key = cacheKey(range.value)
    const cached = cache.get(key)
    if (cached) {
      data.value = cached
      cache.delete(key)
      cache.set(key, cached)
      return
    }

    if (activeController) activeController.abort()
    activeController = new AbortController()
    const controller = activeController
    loading.value = true

    try {
      const stats = statsRangeFor(range.value)
      const result = await fetchLocationHistory({
        start: range.value.start,
        end: range.value.end,
        statsStart: stats.start,
        statsEnd: stats.end,
        signal: controller.signal,
      })
      if (controller !== activeController) return
      data.value = result
      cache.set(key, result)
      while (cache.size > CACHE_LIMIT) {
        const oldest = cache.keys().next().value
        if (oldest === undefined) break
        cache.delete(oldest)
      }
    } catch (err: unknown) {
      if (axios.isCancel(err)) return
      if (err instanceof MissingDawarichConfigError) {
        error.value = err.message
        data.value = null
        return
      }
      error.value =
        err instanceof Error ? err.message : 'Failed to load timeline'
      data.value = null
    } finally {
      if (controller === activeController) {
        loading.value = false
        activeController = null
      }
    }
  }

  function clear() {
    cache.clear()
    data.value = null
    error.value = null
    if (activeController) {
      activeController.abort()
      activeController = null
    }
  }

  return {
    range,
    data,
    entries,
    dailyStats,
    loading,
    error,
    setRange,
    setDay,
    load,
    clear,
  }
})
