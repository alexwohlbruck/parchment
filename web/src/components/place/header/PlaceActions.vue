<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { MessageCircleQuestionIcon } from 'lucide-vue-next'
import { AppRoute } from '@/router/app-route'
import { useAskStore } from '@/stores/ask.store'
import { useAskService } from '@/services/ask/ask.service'
import { useI18n } from 'vue-i18n'
import { Button } from '@/components/ui/button'
import {
  ShareIcon,
  BookmarkPlusIcon,
  BookmarkCheckIcon,
  RouteIcon,
  ArrowDownToDotIcon,
  PencilIcon,
  EllipsisIcon,
} from 'lucide-vue-next'
import { useCollectionsStore } from '@/stores/library/collections.store'
import { useBookmarksService } from '@/services/library/bookmarks.service'
import type { Place } from '@/types/place.types'
import { usePlaceService } from '@/services/place/place.service'
import CollectionPicker from '@/components/library/collections/CollectionPicker.vue'
import { ItemIcon } from '@/components/ui/item-icon'
import { collectionIcon } from '@/lib/library/collection-display'
import ResponsivePopover from '@/components/responsive/ResponsivePopover.vue'
import ResponsiveDropdown from '@/components/responsive/ResponsiveDropdown.vue'
import type { MenuItemDefinition } from '@/components/responsive/menu.types'
import {
  Tooltip,
  TooltipContent,
  TooltipProvider,
  TooltipTrigger,
} from '@/components/ui/tooltip'
import { usePlaceCollections } from '@/composables/library/usePlaceCollections'
import { usePlaceTravelTime } from '@/composables/directions/usePlaceTravelTime'
import { MODE_ICONS } from '@/components/directions/mode-icons'
import { formatDurationLong } from '@/lib/time-format'
import { isAskOffered } from '@/lib/ask/ask-access'

const props = defineProps<{
  place: Partial<Place>
}>()

const emit = defineEmits<{
  directions: []
  directionsFrom: []
  share: []
  edit: []
}>()

const router = useRouter()
const askStore = useAskStore()
useAskService().loadAccess().catch(() => null)

const canAsk = computed(() => {
  const access = askStore.access
  return !!props.place.id && isAskOffered(access)
})

function askAboutPlace() {
  router.push({
    name: AppRoute.ASK,
    query: { place: props.place.id, name: props.place.name?.value ?? undefined },
  })
}

const collectionsStore = useCollectionsStore()
const bookmarksService = useBookmarksService()
const { setBookmarkStatus } = usePlaceService()
const { t } = useI18n()

const bookmarkId = computed(() => props.place?.bookmark?.id || null)

const { collectionIds } = usePlaceCollections(() => props.place)

const travel = usePlaceTravelTime(() => props.place.geometry?.value?.center)
const travelSeconds = computed(() =>
  travel.time.value.state === 'ready' ? travel.time.value.seconds : null)

// The single collection to surface as a colored mini-badge when the
// bookmark lives in exactly one collection. Resolved against the local
// store; null when the count isn't 1 (no badge / count badge instead)
// or the id can't be resolved (stale cache → no badge to avoid flashing
// a placeholder).
const singleCollection = computed(() => {
  if (collectionIds.value.length !== 1) return null
  return collectionsStore.getCollectionById(collectionIds.value[0]) ?? null
})

const canBookmark = computed(() => {
  const ids = props.place.externalIds
  return ids && Object.keys(ids).length > 0
})

const canEdit = computed(() => {
  const osm = props.place.externalIds?.osm
  return Boolean(osm && /^(node|way|relation)\//.test(osm))
})

const moreItems = computed<MenuItemDefinition[]>(() => [
  { type: 'item', label: t('directions.planRoute'), icon: RouteIcon, onSelect: () => emit('directionsFrom') },
  ...(canAsk.value
    ? [{ type: 'item' as const, label: t('ask.aboutPlace.action'), icon: MessageCircleQuestionIcon, onSelect: askAboutPlace }]
    : []),
  ...(canEdit.value
    ? [{ type: 'item' as const, label: t('quickEdit.editPlace'), icon: PencilIcon, onSelect: () => emit('edit') }]
    : []),
])

// `place.collectionIds` is the source of truth for the badge; sync it
// from each picker event without touching the bookmark identity unless
// the bookmark itself was created or deleted. Cast through `any` —
// the bookmark on the place type is the server-inferred shape (with
// `externalIds: unknown`); the web `Bookmark` constrains it to a
// string record. They're the same row at runtime.
function onCollectionsChanged(ids: string[]) {
  const current = props.place?.bookmark
  if (!current) return
  setBookmarkStatus(current as any, ids)
}

function onBookmarkCreated(bookmark: any, ids: string[]) {
  setBookmarkStatus(bookmark, ids)
}

function onBookmarkDeleted() {
  // Don't close the picker — the user can keep going. Local state
  // flips to "unsaved" so the badge disappears; the picker switches
  // to place-mode internally.
  setBookmarkStatus(null, null)
}
</script>

<template>
  <TooltipProvider :delay-duration="200">
    <div class="flex gap-2">
      <Button
        class="flex-1"
        :aria-label="t('directions.directions')"
        @click="emit('directions')"
      >
        <template v-if="travelSeconds !== null">
          <ArrowDownToDotIcon v-if="travel.mode.value === 'multi'" class="mr-2 size-4 -rotate-90" />
          <component :is="MODE_ICONS[travel.mode.value]" v-else class="mr-2 size-4" />
          <span class="tabular-nums">{{ formatDurationLong(travelSeconds) }}</span>
        </template>
        <template v-else>
          <ArrowDownToDotIcon class="mr-2 size-4 -rotate-90" />
          {{ t('directions.directions') }}
        </template>
      </Button>
      <!-- Bookmark button — single behavior regardless of saved state.
           Always opens the picker. Saved state is communicated through
           the corner badge: count of collections (≥2), the single
           collection's icon (=1), or no badge (unsaved). -->
      <ResponsivePopover
        v-if="canBookmark"
        align="end"
        desktop-content-class="w-auto px-0 py-1 min-w-[240px]"
        :peek-height="'400px'"
        modal
        :z-index-offset="10"
        fit-content
        mobile-content-class="pt-5 pb-2 px-1"
      >
        <template #trigger>
          <Tooltip>
            <TooltipTrigger as-child>
              <Button variant="outline" class="relative">
                <BookmarkCheckIcon v-if="collectionIds.length" class="mr-2 size-4" />
                <BookmarkPlusIcon v-else class="mr-2 size-4" />
                {{ collectionIds.length ? t('general.saved') : t('general.save') }}

                <!-- Count badge: 2+ collections. Numeric, neutral
                     muted background so it stays legible across themes
                     without competing with the icon for attention. -->
                <span
                  v-if="collectionIds.length >= 2"
                  class="absolute -top-1 -right-1 min-w-[1rem] h-4 px-1 bg-primary text-primary-foreground ring-2 ring-background rounded-full text-[10px] font-semibold leading-none flex items-center justify-center"
                >
                  {{ collectionIds.length }}
                </span>

                <!-- Single-collection badge: tiny colored swatch with
                     the collection's actual icon, so the user can tell
                     at a glance which collection holds this bookmark. -->
                <span
                  v-else-if="collectionIds.length === 1 && singleCollection"
                  class="absolute -top-1 -right-1 ring-2 ring-background rounded-sm"
                >
                  <ItemIcon v-bind="collectionIcon(singleCollection)" size="xs" />
                </span>
              </Button>
            </TooltipTrigger>
            <TooltipContent>
              {{
                collectionIds.length
                  ? t('library.entities.collections.manage')
                  : t('general.save')
              }}
            </TooltipContent>
          </Tooltip>
        </template>
        <template #content="{ close }">
          <CollectionPicker
            :bookmark="bookmarkId ? ({ id: bookmarkId } as any) : undefined"
            :place="props.place as Place"
            @done="close"
            @collections-changed="onCollectionsChanged"
            @bookmark-created="onBookmarkCreated"
            @bookmark-deleted="onBookmarkDeleted"
          />
        </template>
      </ResponsivePopover>

      <Tooltip>
        <TooltipTrigger as-child>
          <Button size="icon" variant="outline" :aria-label="t('general.share')" @click="emit('share')">
            <ShareIcon class="size-4" />
          </Button>
        </TooltipTrigger>
        <TooltipContent>{{ t('general.share') }}</TooltipContent>
      </Tooltip>

      <ResponsiveDropdown :items="moreItems" align="end" content-class="w-56" anchored>
        <template #trigger="{ open }">
          <Button size="icon" variant="outline" :aria-label="t('general.more')" @click="open">
            <EllipsisIcon class="size-4" />
          </Button>
        </template>
      </ResponsiveDropdown>
    </div>
  </TooltipProvider>
</template>
