<script setup lang="ts">
import { computed, inject, ref, markRaw, h, type Component } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { LngLat } from 'maplibre-gl'
import {
  MoreVerticalIcon,
  NavigationIcon,
  Trash2Icon,
  PlusIcon,
  MapPinIcon,
} from 'lucide-vue-next'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { useBookmarksService } from '@/services/library/bookmarks.service'
import { useDirectionsService } from '@/services/directions/directions.service'
import { PlaceCard } from '@/components/place/card'
import { ItemIcon } from '@/components/ui/item-icon'
import { AppRoute } from '@/router/app-route'
import type { Bookmark } from '@/types/library.types'
import type { Place } from '@/types/place.types'
import SetFrequentDialog from '@/components/library/bookmarks/SetFrequentDialog.vue'
import ResponsiveDropdown from '@/components/responsive/ResponsiveDropdown.vue'
import type { MenuItemDefinition } from '@/components/responsive/menu.types'
import {
  FREQUENT_TYPES,
  FREQUENT_META,
  frequentChipMeta,
  CUSTOM_FREQUENT_ICON,
  CUSTOM_FREQUENT_LABEL_KEY,
  type FrequentType,
} from '@/lib/library/frequents'
import { getPlaceRoute } from '@/lib/place/place-route'
import { HOME_SHEET_MINIMIZE } from '@/lib/sheet/sheet-context'

// Colored icon chips for the "Set as frequent" menu. ResponsiveDropdown renders
// an item's `icon` as a bare component, so wrap ItemIcon (which needs props) in
// a tiny render component per type. inheritAttrs:false keeps the menu's applied
// `size-4` class from overriding ItemIcon's own sizing.
const MENU_ICON = Object.fromEntries(
  ([...FREQUENT_TYPES, 'custom'] as FrequentType[]).map(type => [
    type,
    markRaw({
      inheritAttrs: false,
      render: () =>
        h(ItemIcon, {
          icon: type === 'custom' ? CUSTOM_FREQUENT_ICON : FREQUENT_META[type].icon,
          color: type === 'custom' ? 'parchment' : FREQUENT_META[type].color,
          size: 'xs',
          variant: 'ghost',
        }),
    }),
  ]),
) as unknown as Record<FrequentType, Component>

const { t } = useI18n()
const router = useRouter()
const bookmarksStore = useBookmarksStore()
const bookmarksService = useBookmarksService()
const directionsService = useDirectionsService()

// On the dashboard the row lives inside the mobile sheet — minimize it before
// navigating away. Elsewhere (e.g. the collections panel) this injects the
// no-op default.
const minimizeSheet = inject(HOME_SHEET_MINIMIZE, () => {})

// Every frequent bookmark, with the title/subtitle overrides its row needs:
// canonical types show their fixed label ("Home") over the address; a custom
// frequent shows its own name. The icon and colour come from the bookmark
// itself, resolved by PlaceCard.
const frequentPlaces = computed(() =>
  bookmarksStore.bookmarks
    .filter(b => b.frequentType)
    .map(b => {
      const meta = frequentChipMeta(b)
      const isCanonical = !!meta.labelKey
      return {
        bookmark: b,
        title: isCanonical ? t(meta.labelKey as string) : meta.title ?? b.name,
        secondary: isCanonical ? b.address || b.name : b.address || '',
      }
    }),
)

// Keep the label while the row is sparse (0–1 places); once it's filling up,
// collapse to an icon-only button to save horizontal room.
const showAddLabel = computed(() => frequentPlaces.value.length <= 1)

const pickerOpen = ref(false)
const pickerType = ref<FrequentType>('home')

function openPicker(type: FrequentType) {
  pickerType.value = type
  pickerOpen.value = true
}

// Home / Work / School / Custom options for the "Set as frequent" menu.
const addMenuItems = computed<MenuItemDefinition[]>(() => [
  ...FREQUENT_TYPES.map(type => ({
    type: 'item' as const,
    id: type,
    label: t(FREQUENT_META[type].labelKey),
    icon: MENU_ICON[type],
    onSelect: () => openPicker(type),
  })),
  {
    type: 'item' as const,
    id: 'custom',
    label: t(CUSTOM_FREQUENT_LABEL_KEY),
    icon: MENU_ICON.custom,
    onSelect: () => openPicker('custom'),
  },
])

/** Minimal Place built from a bookmark, enough to seed a directions waypoint. */
function bookmarkToPlace(bookmark: Bookmark): Place {
  return {
    id: bookmark.id,
    name: { value: bookmark.name },
    geometry: {
      value: {
        type: 'point',
        center: { lat: bookmark.lat, lng: bookmark.lng },
      },
    },
    externalIds: bookmark.externalIds,
    address: bookmark.address
      ? { value: { formatted: bookmark.address } }
      : null,
    placeType: { value: 'bookmark' },
  } as unknown as Place
}

function startDirections(bookmark: Bookmark) {
  directionsService.directionsTo({
    lngLat: new LngLat(bookmark.lng, bookmark.lat),
    place: bookmarkToPlace(bookmark),
  })
  minimizeSheet()
  router.push({ name: AppRoute.DIRECTIONS })
}

function openBookmark(bookmark: Bookmark) {
  const ids = bookmark.externalIds as Record<string, string>
  const [key, value] = ids.osm
    ? ['osm', ids.osm]
    : ids.coords
      ? ['coords', ids.coords]
      : [Object.keys(ids)[0], Object.values(ids)[0]]
  if (!key || !value) return
  const route = getPlaceRoute(`${key}/${value}`)
  if (route) {
    minimizeSheet()
    router.push(route)
  }
}

async function removePreset(bookmark: Bookmark) {
  await bookmarksService.clearFrequent(bookmark.id)
}

function placeMenuItems(bookmark: Bookmark): MenuItemDefinition[] {
  return [
    {
      type: 'item',
      id: 'directions',
      label: t('directions.directions'),
      icon: NavigationIcon,
      onSelect: () => startDirections(bookmark),
    },
    {
      type: 'item',
      id: 'open',
      label: t('general.open'),
      icon: MapPinIcon,
      onSelect: () => openBookmark(bookmark),
    },
    {
      type: 'item',
      id: 'remove',
      label: t('general.remove'),
      icon: Trash2Icon,
      variant: 'destructive',
      onSelect: () => removePreset(bookmark),
    },
  ]
}
</script>

<template>
  <div>
    <!-- Horizontally scrolling so a long list of places stays one row -->
    <div class="flex items-stretch gap-2 overflow-x-auto scrollbar-hidden -mx-1 px-1 py-0.5">
      <!-- Tapping the tile starts directions rather than opening the place, so
           the card doesn't navigate on its own. -->
      <PlaceCard
        v-for="entry in frequentPlaces"
        :key="entry.bookmark.id"
        :bookmark="entry.bookmark"
        variant="tile"
        size="xs"
        icon-variant="ghost"
        :title="entry.title"
        :subtitle="entry.secondary"
        :navigate="false"
        class="w-44 cursor-pointer hover:bg-secondary/40"
        @click="startDirections(entry.bookmark)"
      >
        <template #trailing>
          <ResponsiveDropdown
            align="end"
            content-class="w-44"
            :items="placeMenuItems(entry.bookmark)"
            :title="entry.title"
          >
            <template #trigger="{ open }">
              <button
                type="button"
                class="shrink-0 size-5 rounded-md flex items-center justify-center text-muted-foreground hover:bg-secondary/70 hover:text-foreground transition-colors"
                :aria-label="t('general.more')"
                @click.stop="open"
              >
                <MoreVerticalIcon class="size-3.5" />
              </button>
            </template>
          </ResponsiveDropdown>
        </template>
      </PlaceCard>

      <!-- Add: pick a category first — dropdown on desktop, sheet on mobile -->
      <ResponsiveDropdown
        align="start"
        content-class="w-44"
        :items="addMenuItems"
        :title="t('dashboard.yourPlaces.add')"
      >
        <template #trigger="{ open }">
          <button
            type="button"
            class="shrink-0 self-stretch rounded-xl border border-dashed flex items-center justify-center gap-1.5 text-muted-foreground hover:bg-secondary/30 hover:text-foreground transition-colors"
            :class="showAddLabel ? 'px-3' : 'w-9'"
            :aria-label="t('dashboard.yourPlaces.add')"
            :title="t('dashboard.yourPlaces.add')"
            @click="open"
          >
            <PlusIcon class="size-4" />
            <span v-if="showAddLabel" class="text-xs whitespace-nowrap">
              {{ t('dashboard.yourPlaces.add') }}
            </span>
          </button>
        </template>
      </ResponsiveDropdown>
    </div>

    <SetFrequentDialog v-model:open="pickerOpen" :frequent-type="pickerType" />
  </div>
</template>
