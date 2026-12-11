<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Card } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import { Spinner } from '@/components/ui/spinner'
import { ItemRow } from '@/components/ui/item-row'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { MoreVertical, UserMinus, MapPin, RefreshCwIcon, EyeIcon } from 'lucide-vue-next'
import { AppRoute } from '@/router/app-route'
import type { Friendship } from '@/services/friends/friends.service'
import type { FriendLocation } from '@/composables/friends/useFriendLocations'
import { useLocationClock } from '@/composables/friends/useLocationClock'
import { isLocationStale } from '@/lib/friends/friend-location'
import { handleAlias, handleDomain, isRemoteHandle } from '@/lib/identity/handle'
import { friendDisplayName } from '@/lib/identity/display-name'
import { formatTimeAgo } from '@/lib/time-format'
import { useIdentityStore } from '@/stores/identity/identity.store'
import { isShareActive } from '@server/lib/location/location-share'
import {
  formatShareTimeLeft,
  type LocationShareState,
  type ShareDuration,
} from '@/lib/friends/share-duration'
import UserAvatar from '@/components/identity/UserAvatar.vue'
import ShareDurationMenu from './ShareDurationMenu.vue'
import LocationShareToggle from './LocationShareToggle.vue'

const { t } = useI18n()
const now = useLocationClock()

interface Props {
  friend: Friendship
  friendLocation?: FriendLocation
  locationConfig?: LocationShareState
  locationSaving?: boolean
}

const props = defineProps<Props>()

const isSharing = computed(
  () => !!props.locationConfig && isShareActive(props.locationConfig, now.value),
)
const timeLeft = computed(() =>
  isSharing.value
    ? formatShareTimeLeft(props.locationConfig?.expiresAt ?? null, t, now.value)
    : null,
)

const identityStore = useIdentityStore()
const sharingUnavailable = computed(
  () =>
    !isSharing.value &&
    isRemoteHandle(props.friend.friendHandle, handleDomain(identityStore.handle ?? '')),
)

const emit = defineEmits<{
  remove: [friend: Friendship]
  share: [friendHandle: string, duration: ShareDuration]
  stopSharing: [friendHandle: string]
  syncKeys: []
}>()

const share = (duration: ShareDuration) =>
  emit('share', props.friend.friendHandle, duration)

const alias = computed(() => handleAlias(props.friend.friendHandle))
const domain = computed(() => handleDomain(props.friend.friendHandle))
const displayName = computed(() => friendDisplayName(props.friend))

const locationTimeAgo = computed(() => {
  if (!props.friendLocation) return null
  void now.value
  return formatTimeAgo(props.friendLocation.updatedAt, t)
})

const isLocationFresh = computed(
  () =>
    !!props.friendLocation &&
    !isLocationStale(props.friendLocation.updatedAt, now.value.getTime()),
)
</script>

<template>
  <Card class="overflow-hidden group">
    <div class="flex items-center pr-3">
      <ItemRow
        :title="displayName"
        :to="{ name: AppRoute.FRIEND_DETAIL, params: { handle: friend.friendHandle } }"
        variant="plain"
        size="md"
        has-details
        class="flex-1 min-w-0"
      >
        <template #icon>
          <UserAvatar
            :name="displayName"
            :picture="friend.friendPicture"
            class="shrink-0"
            fallback-class="text-sm"
          />
        </template>
        <template #details>
          <p class="text-xs text-muted-foreground truncate leading-tight">
            {{ alias }}<span v-if="domain">@{{ domain }}</span>
          </p>
          <div v-if="friend.locationOnRequest" class="flex items-center gap-1 mt-0.5 text-[11px] text-muted-foreground">
            <EyeIcon class="size-3 shrink-0" />
            <span class="truncate">{{ t('friends.looks.tapToSee') }}</span>
          </div>
          <div v-else-if="friendLocation" class="flex items-center gap-1.5 mt-0.5">
            <div
              class="size-1.5 rounded-full shrink-0"
              :class="isLocationFresh ? 'bg-forest-500' : 'bg-muted-foreground/50'"
            />
            <span class="text-[11px] text-muted-foreground truncate">
              {{ locationTimeAgo }}
            </span>
          </div>
        </template>
      </ItemRow>

      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button
            variant="ghost"
            size="icon"
            class="size-7 shrink-0"
            :label="t('general.more')"
          >
            <MoreVertical class="size-3.5" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          <DropdownMenuItem @click="emit('syncKeys')">
            <RefreshCwIcon class="size-4" />
            {{ t('friends.detail.syncKeys') }}
          </DropdownMenuItem>
          <DropdownMenuItem
            @click="emit('remove', friend)"
            class="text-destructive"
          >
            <UserMinus class="size-4" />
            {{ t('friends.removeFriend') }}
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
    </div>

    <div
      class="px-3 py-2 flex items-center justify-between gap-3 border-t border-border/50 bg-muted/30"
    >
      <div class="flex items-center gap-2 text-xs">
        <MapPin
          class="size-3.5 shrink-0"
          :class="isSharing ? 'text-primary' : 'text-muted-foreground'"
        />
        <span class="text-muted-foreground">{{
          t('friends.locationSharing')
        }}</span>
      </div>

      <span
        v-if="sharingUnavailable"
        class="text-xs text-muted-foreground text-right"
      >
        {{ t('friends.remoteLocationUnavailable') }}
      </span>
      <div v-else class="flex items-center gap-2">
        <Spinner v-if="locationSaving" class="size-3.5" />
        <ShareDurationMenu v-if="timeLeft" :disabled="locationSaving" @select="share">
          <button
            type="button"
            class="text-xs text-muted-foreground tabular-nums hover:text-foreground transition-colors"
            :aria-label="t('friends.sharing.change')"
          >
            {{ timeLeft }}
          </button>
        </ShareDurationMenu>
        <LocationShareToggle
          :sharing="isSharing"
          :disabled="locationSaving"
          @share="share"
          @stop="emit('stopSharing', friend.friendHandle)"
        />
      </div>
    </div>
  </Card>
</template>
