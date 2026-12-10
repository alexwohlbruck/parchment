import { computed, onScopeDispose, ref, shallowRef, type Ref } from 'vue'
import { useLocationService } from '@/services/friends/location-share.service'
import { LIVE_INTERVAL_MS } from '@/lib/friends/friend-location'
import {
  isLiveActive,
  isUpdating,
  isWaiting,
  shouldRequest,
} from '@/lib/friends/location-request'
import type { RequestAnswer, RequestReason } from '@/types/devices.types'

/**
 * Asks a friend's phone for a fresh fix while their page is open: once on
 * open, again on refresh, and every 45 s in live mode until 5 min pass
 * without an interaction or the page goes to the background.
 */
export function useLocationRequest(options: {
  handle: Ref<string>
  lastFixAt: Ref<Date | null | undefined>
  enabled: Ref<boolean>
}) {
  const locationService = useLocationService()
  const pending = shallowRef<RequestAnswer | null>(null)
  const missed = ref(false)

  let lastInteractionAt = Date.now()
  let liveTimer: ReturnType<typeof setInterval> | null = null
  let expiryTimer: ReturnType<typeof setTimeout> | null = null

  // The expiry timer clears `pending`, so this needs no clock of its own.
  const updating = computed(() => isUpdating(pending.value, options.lastFixAt.value, Date.now()))

  async function request(reason: RequestReason) {
    if (!options.enabled.value) return
    let answer: RequestAnswer
    try {
      answer = await locationService.requestLocation(options.handle.value, reason)
    } catch {
      return
    }
    if (answer.status === 'unavailable') missed.value = true
    if (!isWaiting(answer.status)) return

    missed.value = false
    pending.value = answer
    if (expiryTimer) clearTimeout(expiryTimer)
    expiryTimer = setTimeout(
      () => {
        const fix = options.lastFixAt.value
        if (!fix || fix.getTime() < new Date(answer.requestedAt).getTime()) missed.value = true
        pending.value = null
      },
      Math.max(0, new Date(answer.expiresAt).getTime() - Date.now()),
    )
  }

  function liveTick() {
    if (!isLiveActive(lastInteractionAt, Date.now())) return stopLive()
    void request('live')
  }

  function startLive() {
    liveTimer ??= setInterval(liveTick, LIVE_INTERVAL_MS)
  }

  function stopLive() {
    if (liveTimer) clearInterval(liveTimer)
    liveTimer = null
  }

  /** The page opened, was pulled to refresh, or its status was tapped. */
  function open() {
    lastInteractionAt = Date.now()
    if (shouldRequest(options.lastFixAt.value, Date.now())) void request('open')
    startLive()
  }

  /** Any scroll or tap on the page keeps live mode going. */
  function interact() {
    lastInteractionAt = Date.now()
    startLive()
  }

  function handleVisibility() {
    if (document.hidden) stopLive()
    else open()
  }

  document.addEventListener('visibilitychange', handleVisibility)

  onScopeDispose(() => {
    stopLive()
    if (expiryTimer) clearTimeout(expiryTimer)
    document.removeEventListener('visibilitychange', handleVisibility)
  })

  return { updating, missed, open, interact }
}
