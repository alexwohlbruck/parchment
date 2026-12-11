<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { useFriendsStore } from '@/stores/friends/friends.store'
import { useFriendKeyPinsStore } from '@/stores/friends/friend-key-pins.store'
import { deriveSafetyNumber } from '@/lib/identity/key-pinning'
import { exportPublicKey } from '@/lib/identity/key-derivation'
import { useLocationClock } from '@/composables/friends/useLocationClock'
import { isLocationStale } from '@/lib/friends/friend-location'
import { useIdentityStore } from '@/stores/identity/identity.store'
import { handleDomain, isRemoteHandle } from '@/lib/identity/handle'
import { useFriendLocations } from '@/composables/friends/useFriendLocations'
import { useRemoveFriend } from '@/composables/friends/useRemoveFriend'
import { useSyncFriendKeys } from '@/composables/friends/useSyncFriendKeys'
import { useAppService } from '@/services/app.service'
import { useLocationService } from '@/services/friends/location-share.service'
import { useLocationShare } from '@/composables/friends/useLocationShare'
import { useLocationRequest } from '@/composables/friends/useLocationRequest'
import { usePrimaryNotice } from '@/composables/devices/usePrimaryNotice'
import { useDevicesStore } from '@/stores/devices/devices.store'
import { appEventBus } from '@/lib/event-bus'
import { Spinner } from '@/components/ui/spinner'
import { isShareActive } from '@server/lib/location/location-share'
import {
  formatShareStatus,
  type LocationShareState,
  type ShareDuration,
} from '@/lib/friends/share-duration'
import { formatClock } from '@/lib/directions/trip-display'
import ShareDurationMenu from '@/components/friends/ShareDurationMenu.vue'
import LocationShareToggle from '@/components/friends/LocationShareToggle.vue'
import UserAvatar from '@/components/identity/UserAvatar.vue'
import FriendKeysUnreadableAlert from '@/components/friends/FriendKeysUnreadableAlert.vue'
import { friendDisplayName } from '@/lib/identity/display-name'
import { AppRoute } from '@/router/app-route'
import { Button } from '@/components/ui/button'
import { Separator } from '@/components/ui/separator'
import {
  MapPinIcon,
  ShieldIcon,
  KeyIcon,
  MoreHorizontalIcon,
  RefreshCwIcon,
  TrashIcon,
  BatteryIcon,
  BatteryChargingIcon,
  ArrowRightIcon,
  ShieldAlertIcon,
  ShieldCheckIcon,
  ChevronDownIcon,
} from 'lucide-vue-next'
import CopyButton from '@/components/ui/copy-button/CopyButton.vue'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from '@/components/ui/popover'
import { useMapService } from '@/services/map/map.service'
import { useDirectionsService } from '@/services/directions/directions.service'
import { useUnits } from '@/composables/useUnits'
import { formatTimeAgo as sharedTimeAgo } from '@/lib/time-format'

const props = defineProps<{
  handle: string
}>()

const router = useRouter()
const { t } = useI18n()
const friendsStore = useFriendsStore()
const pinsStore = useFriendKeyPinsStore()
const now = useLocationClock()
const identityStore = useIdentityStore()
const appService = useAppService()
const { removeFriend } = useRemoveFriend()
const locationService = useLocationService()
const locationShare = useLocationShare()
const mapService = useMapService()
const directionsService = useDirectionsService()
const { formatSpeed, formatElevation } = useUnits()

const { friends } = storeToRefs(friendsStore)
const friendLocations = useFriendLocations()

const locationConfig = ref<LocationShareState | null>(null)

const isLoading = ref(true)
const { isSyncing, syncKeys } = useSyncFriendKeys()
const isSavingConfig = computed(() => locationShare.savingHandle.value !== null)

// Get the handle from props (Vue Router automatically decodes URL params)
const friendHandle = computed(() => props.handle)

// Find the friend by handle
const friend = computed(() => {
  return friends.value.find(f => f.friendHandle === friendHandle.value)
})

// Get friend's location
const friendLocation = computed(() => {
  return friendLocations.getLocationForFriend(friendHandle.value)
})

const formatTimeAgo = (input: Date | string | number) =>
  sharedTimeAgo(input, t, { absoluteAfterDays: Infinity })

const displayName = computed(() => (friend.value ? friendDisplayName(friend.value) : ''))

const isLocationFresh = computed(
  () =>
    !!friendLocation.value &&
    !isLocationStale(friendLocation.value.updatedAt, now.value.getTime()),
)

const lastSeenAgo = computed(() => {
  void now.value
  return friendLocation.value
    ? formatTimeAgo(friendLocation.value.location.timestamp)
    : ''
})

const isSharing = computed(
  () => !!locationConfig.value && isShareActive(locationConfig.value, now.value),
)

const sharingStatus = computed(() =>
  isSharing.value
    ? formatShareStatus(locationConfig.value?.expiresAt ?? null, t, formatClock, now.value)
    : t('friends.detail.sharingDisabled'),
)

const { signingPublicKey } = storeToRefs(identityStore)

const isOnOtherServer = computed(
  () =>
    !!friend.value &&
    isRemoteHandle(friend.value.friendHandle, handleDomain(identityStore.handle ?? '')),
)

const onRequest = computed(() => !!friend.value?.locationOnRequest)
const devicesStore = useDevicesStore()
const { sharedFrom } = usePrimaryNotice()
const locationRequest = useLocationRequest({
  handle: friendHandle,
  lastFixAt: computed(() => friendLocation.value?.updatedAt),
  enabled: computed(() => !!friend.value && !isOnOtherServer.value),
})
const { updating } = locationRequest
const showUnavailable = computed(
  () => onRequest.value && locationRequest.missed.value && !friendLocation.value && !updating.value,
)

function handleLocationConfigChanged({
  friendHandle: handle,
  ...state
}: { friendHandle: string } & LocationShareState) {
  if (handle === friendHandle.value) locationConfig.value = state
}
const pin = computed(() =>
  friend.value ? pinsStore.statusFor(friend.value.friendHandle) : undefined,
)
const keysChanged = computed(() => pin.value?.status === 'mismatch')
const keysUnreadable = computed(() => pin.value?.status === 'unreadable')
const safetyNumber = computed(() => {
  const mine = signingPublicKey.value
  const theirs = friend.value?.friendSigningKey
  if (!mine || !theirs) return null
  try {
    return deriveSafetyNumber(exportPublicKey(mine), theirs)
  } catch {
    return null
  }
})

watch(
  () => friend.value && `${friend.value.friendSigningKey}|${friend.value.friendEncryptionKey}`,
  () => {
    if (friend.value) void pinsStore.check(friend.value)
  },
  { immediate: true },
)

async function trustNewKeys() {
  if (!friend.value) return
  try {
    await pinsStore.acceptKeys(friend.value)
    appService.toast.success(t('friends.detail.keysTrusted'))
    await friendLocations.fetchLocations()
  } catch (error) {
    appService.toast.error(t('friends.detail.trustFailed'), { cause: error })
  }
}

async function markVerified() {
  if (friend.value) await pinsStore.markVerified(friend.value)
}

function getDirections() {
  if (!friendLocation.value) return

  const { lat, lng } = friendLocation.value.location
  const waypoint = {
    lngLat: { lng, lat },
    place: {
      id: `friend-${friend.value!.friendHandle}`,
      name: { value: displayName.value, sourceId: '' },
      geometry: { value: { type: 'point' as const, center: { lat, lng } }, sourceId: '' },
      externalIds: {},
      address: null,
      placeType: { value: 'friend', sourceId: '' },
    },
  }

  directionsService.directionsTo(waypoint)
  router.push({ name: AppRoute.DIRECTIONS })
}

async function loadLocationConfig() {
  try {
    const configs = await locationService.getE2eeConfigs()
    const config = configs.find(c => c.friendHandle === friendHandle.value)
    locationConfig.value = {
      enabled: config?.enabled ?? false,
      expiresAt: config?.expiresAt ?? null,
    }
  } catch (error) {
    console.error('Failed to load location config:', error)
  }
}

async function saveSharing(save: (handle: string) => Promise<LocationShareState>) {
  if (!friend.value) return
  try {
    locationConfig.value = await save(friend.value.friendHandle)
  } catch (error) {
    console.error('Failed to change sharing:', error)
    appService.toast.error(t('friends.detail.syncFailed'), { cause: error })
  }
}

const shareFor = (duration: ShareDuration) =>
  saveSharing(handle => locationShare.share(handle, duration))
const stopSharing = () => saveSharing(locationShare.stopSharing)

// Center map on friend's location
function centerMapOnFriend() {
  if (!friendLocation.value) return
  mapService.flyTo({
    center: [
      friendLocation.value.location.lng,
      friendLocation.value.location.lat,
    ],
    zoom: 15,
  })
}

async function handleRemoveFriend() {
  if (!friend.value) return

  if (await removeFriend(friend.value)) {
    router.push({ name: AppRoute.LOOKOUT })
  }
}

onMounted(async () => {
  try {
    await identityStore.initialize()
    await friendsStore.loadAll()
  } catch (error) {
    // The cached list still renders; only a missing friend redirects.
    console.warn('Failed to refresh friends:', error)
  }
  await loadLocationConfig()
  await friendLocations.fetchLocations()
  isLoading.value = false
  friendLocations.revealedHandle.value = friendHandle.value
  locationRequest.open()
  if (!devicesStore.loaded) devicesStore.load().catch(() => undefined)

  // Center map on friend's location when detail opens
  centerMapOnFriend()
})

appEventBus.on('location-config:changed', handleLocationConfigChanged)

onUnmounted(() => {
  appEventBus.off('location-config:changed', handleLocationConfigChanged)
  friendLocations.revealedHandle.value = null
  // An on-request friend's fix is for this page only.
  if (onRequest.value) friendLocations.removeLocation(friendHandle.value)
})

// Redirect if friend not found after loading
watch([isLoading, friend], ([loading, f]) => {
  if (!loading && !f) {
    router.push({ name: AppRoute.LOOKOUT })
  }
})
</script>

<template>
  <div v-if="isLoading" class="min-h-full flex items-center justify-center">
    <div class="animate-pulse text-muted-foreground">
      {{ t('general.loading') }}
    </div>
  </div>

  <div
    v-else-if="friend"
    class="min-h-full flex flex-col"
    @pointerdown.passive="locationRequest.interact"
    @wheel.passive="locationRequest.interact"
  >
    <div class="flex-1 pt-2 pb-4">
      <div class="px-4">

    <!-- Hero profile -->
    <div class="flex flex-col items-center pt-2 pb-5">
      <UserAvatar
        :name="displayName"
        :picture="friend.friendPicture"
        class="size-20 ring-4 ring-background shadow-lg"
        fallback-class="text-2xl font-medium"
      />

      <p class="text-xl font-semibold mt-3">{{ displayName }}</p>

      <div class="flex items-center gap-1 mt-0.5">
        <span class="text-sm text-muted-foreground">{{ friend.friendHandle }}</span>
        <CopyButton :text="friend.friendHandle" size="xs" variant="ghost" class="size-5 shrink-0" />
      </div>

      <!-- Status pill -->
      <div v-if="friendLocation || updating" class="mt-2.5">
        <button
          type="button"
          class="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-medium"
          :class="isLocationFresh || updating
            ? 'bg-forest-500/10 text-forest-700 dark:text-forest-400'
            : 'bg-amber-500/10 text-amber-700 dark:text-amber-400'"
          @click="locationRequest.open"
        >
          <template v-if="updating">
            <Spinner class="size-3" />
            {{ t('friends.detail.updating') }}
          </template>
          <template v-else>
            <div
              class="size-1.5 rounded-full"
              :class="isLocationFresh ? 'bg-forest-500' : 'bg-amber-500'"
            />
            {{ isLocationFresh ? t('friends.detail.recentlySeen') : t('friends.detail.lastSeen') }}
            &middot;
            {{ lastSeenAgo }}
          </template>
        </button>
      </div>

      <!-- Action buttons -->
      <div class="flex items-center gap-2 mt-4 w-full">
        <Button
          class="flex-1 gap-2"
          :disabled="!friendLocation"
          @click="getDirections"
        >
          <ArrowRightIcon class="size-4" />
          {{ t('friends.detail.directions') }}
        </Button>
        <DropdownMenu>
          <DropdownMenuTrigger asChild>
            <Button variant="outline" size="icon" class="shrink-0" :label="t('general.more')">
              <MoreHorizontalIcon class="size-4" />
            </Button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" class="w-48">
            <DropdownMenuItem @click="syncKeys" :disabled="isSyncing">
              <RefreshCwIcon
                class="size-4"
                :class="{ 'animate-spin': isSyncing }"
              />
              {{ t('friends.detail.syncKeys') }}
            </DropdownMenuItem>
            <DropdownMenuSeparator />
            <DropdownMenuItem
              class="text-destructive"
              @click="handleRemoveFriend"
            >
              <TrashIcon class="size-4" />
              {{ t('friends.detail.removeFriend') }}
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </div>
    </div>

    <FriendKeysUnreadableAlert class="mb-4" />

    <div
      v-if="keysChanged"
      class="mb-4 rounded-lg border border-amber-500/30 bg-amber-500/5 p-3 space-y-2.5"
    >
      <div class="flex items-start gap-2.5">
        <ShieldAlertIcon class="size-4 text-amber-600 dark:text-amber-400 shrink-0 mt-0.5" />
        <div class="space-y-1">
          <p class="text-sm font-medium">
            {{ t('friends.detail.keyChangedTitle', { name: displayName }) }}
          </p>
          <p class="text-xs text-muted-foreground">
            {{ t('friends.detail.keyChangedDescription') }}
          </p>
        </div>
      </div>
      <p v-if="safetyNumber" class="text-center font-mono text-base tabular-nums">
        {{ safetyNumber }}
      </p>
      <Button size="sm" class="w-full" @click="trustNewKeys">
        {{ t('friends.detail.trustNewKeys') }}
      </Button>
    </div>

    <p v-if="showUnavailable" class="mb-3 text-center text-xs text-muted-foreground">
      {{ t('friends.looks.unavailable', { name: displayName }) }}
    </p>

    <!-- Location details -->
    <template v-if="friendLocation">
      <Separator />
      <div class="py-3 space-y-2">
        <div class="flex items-center gap-2 text-xs text-muted-foreground">
          <MapPinIcon class="size-3.5 shrink-0" />
          <span class="tabular-nums">
            {{ friendLocation.location.lat.toFixed(5) }}, {{ friendLocation.location.lng.toFixed(5) }}
          </span>
        </div>

        <div class="grid grid-cols-2 gap-x-4 gap-y-1.5 text-xs">
          <div v-if="friendLocation.location.accuracy" class="flex items-center justify-between">
            <span class="text-muted-foreground">{{ t('friends.detail.accuracy') }}</span>
            <span class="tabular-nums">&plusmn;{{ Math.round(friendLocation.location.accuracy) }}m</span>
          </div>
          <div v-if="friendLocation.location.altitude != null && friendLocation.location.altitude !== 0" class="flex items-center justify-between">
            <span class="text-muted-foreground">{{ t('friends.detail.altitude') }}</span>
            <span class="tabular-nums">{{ formatElevation(friendLocation.location.altitude) }}</span>
          </div>
          <div v-if="friendLocation.location.speed != null" class="flex items-center justify-between">
            <span class="text-muted-foreground">{{ t('friends.detail.speed') }}</span>
            <span class="tabular-nums">
              <template v-if="friendLocation.location.speed > 0.5">{{ formatSpeed(friendLocation.location.speed) }}</template>
              <template v-else>{{ t('friends.detail.stationary') }}</template>
            </span>
          </div>
          <div v-if="friendLocation.location.heading != null" class="flex items-center justify-between">
            <span class="text-muted-foreground">{{ t('friends.detail.heading') }}</span>
            <span class="tabular-nums">{{ Math.round(friendLocation.location.heading) }}&deg;</span>
          </div>
          <div v-if="friendLocation.location.battery != null" class="flex items-center justify-between">
            <span class="text-muted-foreground">{{ t('friends.detail.battery') }}</span>
            <span class="tabular-nums flex items-center gap-1">
              {{ Math.round(friendLocation.location.battery * 100) }}%
              <component
                :is="friendLocation.location.batteryCharging ? BatteryChargingIcon : BatteryIcon"
                class="size-3"
                :class="friendLocation.location.batteryCharging ? 'text-forest-500' : 'text-muted-foreground'"
              />
            </span>
          </div>
        </div>
        <p v-if="onRequest" class="text-xs text-muted-foreground">
          {{ t('friends.looks.theyllKnow', { name: displayName }) }}
        </p>
      </div>
    </template>

    <Separator />

    <!-- Location Sharing -->
    <div class="flex items-center justify-between gap-3 py-3">
      <div class="flex items-center gap-2.5 min-w-0">
        <MapPinIcon
          class="size-4 shrink-0"
          :class="isSharing ? 'text-primary' : 'text-muted-foreground'"
        />
        <div class="min-w-0">
          <p class="text-sm font-medium">{{ t('friends.detail.shareMyLocation') }}</p>
          <p v-if="isOnOtherServer && !isSharing" class="text-xs text-muted-foreground">
            {{ t('friends.remoteLocationUnavailable') }}
          </p>
          <ShareDurationMenu v-else-if="isSharing" :disabled="isSavingConfig" @select="shareFor">
            <button
              type="button"
              class="flex items-center gap-0.5 text-xs text-muted-foreground tabular-nums hover:text-foreground transition-colors text-left"
              :aria-label="t('friends.sharing.change')"
            >
              {{ sharingStatus }}
              <ChevronDownIcon class="size-3 shrink-0" />
            </button>
          </ShareDurationMenu>
          <p v-else class="text-xs text-muted-foreground">{{ sharingStatus }}</p>
          <p v-if="isSharing && sharedFrom" class="text-xs text-muted-foreground">{{ sharedFrom }}</p>
        </div>
      </div>
      <LocationShareToggle
        :sharing="isSharing"
        :disabled="isSavingConfig || (!isSharing && isOnOtherServer)"
        @share="shareFor"
        @stop="stopSharing"
      />
    </div>

    <Separator />

    <!-- E2EE Notice -->
    <Popover>
      <PopoverTrigger asChild>
        <button class="flex items-center gap-2.5 py-3 w-full text-left cursor-pointer group">
          <ShieldIcon class="size-4 text-muted-foreground shrink-0" />
          <div class="flex-1">
            <p class="text-sm font-medium">{{ t('friends.e2ee.title') }}</p>
            <p class="text-xs text-muted-foreground">{{ t('friends.e2ee.description') }}</p>
          </div>
          <KeyIcon class="size-3.5 text-muted-foreground/50 group-hover:text-muted-foreground transition-colors" />
        </button>
      </PopoverTrigger>
      <PopoverContent class="w-72" align="start">
        <div class="space-y-3">
          <div class="flex items-center gap-2">
            <KeyIcon class="size-3.5 text-muted-foreground" />
            <p class="font-medium text-sm">{{ t('friends.detail.security') }}</p>
          </div>
          <div v-if="safetyNumber && !keysChanged && !keysUnreadable" class="space-y-1">
            <p class="text-[10px] text-muted-foreground">{{ t('friends.detail.safetyNumber') }}</p>
            <p class="font-mono text-sm tabular-nums">{{ safetyNumber }}</p>
            <p class="text-[10px] text-muted-foreground">
              {{ t('friends.detail.safetyNumberDescription', { name: displayName }) }}
            </p>
            <p v-if="pin?.verified" class="flex items-center gap-1 text-xs text-forest-700 dark:text-forest-400">
              <ShieldCheckIcon class="size-3.5" />
              {{ t('friends.detail.verified') }}
            </p>
            <Button v-else size="sm" variant="outline" class="w-full mt-1" @click="markVerified">
              {{ t('friends.detail.markVerified') }}
            </Button>
          </div>
          <div class="space-y-1">
            <p class="text-[10px] text-muted-foreground">{{ t('friends.detail.encryptionKey') }}</p>
            <div class="flex items-start gap-1.5">
              <code class="flex-1 text-[10px] font-mono text-muted-foreground/80 bg-muted p-1.5 rounded break-all leading-relaxed max-h-16 overflow-y-auto">{{ friend.friendEncryptionKey ?? 'N/A' }}</code>
              <CopyButton v-if="friend.friendEncryptionKey" :text="friend.friendEncryptionKey" class="shrink-0" />
            </div>
          </div>
          <div class="space-y-1">
            <p class="text-[10px] text-muted-foreground">{{ t('friends.detail.signingKey') }}</p>
            <div class="flex items-start gap-1.5">
              <code class="flex-1 text-[10px] font-mono text-muted-foreground/80 bg-muted p-1.5 rounded break-all leading-relaxed max-h-16 overflow-y-auto">{{ friend.friendSigningKey ?? 'N/A' }}</code>
              <CopyButton v-if="friend.friendSigningKey" :text="friend.friendSigningKey" class="shrink-0" />
            </div>
          </div>
        </div>
      </PopoverContent>
    </Popover>
      </div>
    </div>
  </div>
</template>
