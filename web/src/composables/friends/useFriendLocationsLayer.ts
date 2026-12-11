/**
 * Friend Locations Layer Controller
 *
 * Manages the friend-locations feature globally: hydrates state when the
 * map layer becomes visible and keeps the broadcaster following the
 * sharing settings. Realtime push of friends' locations is handled by
 * `friend-locations-realtime.ts` regardless of layer visibility.
 */

import { watch, computed } from 'vue'
import { storeToRefs } from 'pinia'
import { createSharedComposable } from '@vueuse/core'
import { useRouter } from 'vue-router'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useIdentityStore } from '@/stores/identity/identity.store'
import { useFriendsStore } from '@/stores/friends/friends.store'
import { useDevicesStore } from '@/stores/devices/devices.store'
import { useFriendLocations } from '@/composables/friends/useFriendLocations'
import { useMapService } from '@/services/map/map.service'
import { mapEventBus } from '@/lib/event-bus'
import { AppRoute } from '@/router/app-route'

function friendLocationsLayerComposable() {
  const layersStore = useLayersStore()
  const identityStore = useIdentityStore()
  const friendsStore = useFriendsStore()
  const devicesStore = useDevicesStore()
  const friendLocations = useFriendLocations()
  const mapService = useMapService()
  const router = useRouter()

  const { layers } = storeToRefs(layersStore)
  const { isSetupComplete } = storeToRefs(identityStore)

  // Find the friends layer
  const friendsLayer = computed(() => {
    return layers.value.find(
      l => l.configuration?.id === 'friends-locations'
    )
  })

  const isLayerVisible = computed(() => {
    return friendsLayer.value?.visible ?? false
  })

  let initialized = false
  let stopWatchers: (() => void) | null = null

  /** Start showing friends' locations for the signed-in user. */
  async function initialize() {
    if (initialized) return
    initialized = true

    mapEventBus.on('click:friend-marker', handleFriendMarkerClick)
    mapEventBus.on('click:device-marker', handleDeviceMarkerClick)
    const stopVisible = watch(isLayerVisible, (visible) => {
      if (visible && isSetupComplete.value) void hydrate()
    })
    const stopSetup = watch(isSetupComplete, (complete) => {
      if (complete && isLayerVisible.value) void hydrate()
    })
    stopWatchers = () => {
      stopVisible()
      stopSetup()
    }

    try {
      await identityStore.initialize()
      await friendsStore.loadAll()
    } catch (err) {
      console.warn('[friend-locations] initial load failed', err)
    }
    if (!initialized || !isSetupComplete.value) return
    if (isLayerVisible.value) void hydrate()
  }

  function handleFriendMarkerClick({ friendHandle }: { friendHandle: string }) {
    router.push({
      name: AppRoute.FRIEND_DETAIL,
      params: { handle: friendHandle },
    })
  }

  function handleDeviceMarkerClick({ deviceId }: { deviceId: string }) {
    router.push({ name: AppRoute.DEVICE_DETAIL, params: { id: deviceId } })
  }

  async function hydrate() {
    devicesStore.load().catch((err) => console.warn('[devices] load failed', err))
    await friendsStore.syncKeys()
    await friendLocations.fetchLocations()
  }

  /** Tear down everything held for the signed-in user. */
  function cleanup() {
    stopWatchers?.()
    stopWatchers = null
    friendLocations.cleanup()
    mapEventBus.off('click:friend-marker', handleFriendMarkerClick)
    mapEventBus.off('click:device-marker', handleDeviceMarkerClick)
    initialized = false
  }

  return {
    isLayerVisible,
    initialize,
    cleanup,
  }
}

export const useFriendLocationsLayer = createSharedComposable(friendLocationsLayerComposable)
