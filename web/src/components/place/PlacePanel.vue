<script setup lang="ts">
import OfflineDataNotice from '@/components/offline/OfflineDataNotice.vue'
import {
  ref,
  watch,
  computed,
  inject,
  onUnmounted,
  nextTick,
  toRef,
  type Ref,
} from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { AppRoute } from '@/router'
import { LngLat } from 'maplibre-gl'
import { useDirectionsService } from '@/services/directions.service'
import { getPrimaryPhoto, getLogoPhoto } from '@/types/place.types'
import type { Place } from '@/types/place.types'
import { useAppService } from '@/services/app.service'
import { findScrollAncestor } from '@/lib/scroll'
import { Skeleton, SkeletonText } from '@/components/ui/skeleton'

import PlaceHeader from './header/PlaceHeader.vue'
import PlaceGallery from './gallery/PlaceGallery.vue'
import PlaceActions from './header/PlaceActions.vue'
import PlaceSources from './sources/PlaceSources.vue'
import PlaceListings from './listings/PlaceListings.vue'
import DetailsList from './details/DetailsList.vue'
import ReviewsSection from './reviews/ReviewsSection.vue'
import { useCanReviewPlace } from '@/composables/place/useCanReviewPlace'
import PlaceWidgets from './widgets/PlaceWidgets.vue'
import PlaceVisitHistoryWidget from '@/components/timeline/PlaceVisitHistoryWidget.vue'
import NearbyCategories from './details/NearbyCategories.vue'
import PlaceCollections from './details/PlaceCollections.vue'
import BrandSeeAllChip from './details/BrandSeeAllChip.vue'
import PlaceDisplayChips from './details/PlaceDisplayChips.vue'
import UnmappedPlaceCard from './details/UnmappedPlaceCard.vue'
import PlaceBooking from './booking/PlaceBooking.vue'
import PanelLayout from '@/components/sheet/layouts/PanelLayout.vue'
import SheetPageHost from '@/components/sheet/SheetPageHost.vue'
import { EmptyState } from '@/components/ui/empty-state'
import { useConnectivity } from '@/composables/useConnectivity'
import {
  ArrowDownToDotIcon,
  CalendarCheckIcon,
  GlobeIcon,
  MapPinOffIcon,
  PencilIcon,
  PhoneIcon,
  RouteIcon,
  ShareIcon,
} from 'lucide-vue-next'
import {
  useContextualCommands,
  type ContextualCommand,
} from '@/composables/command/useContextualCommands'
import { useExternalLink } from '@/composables/useExternalLink'
import { placeWebsites } from '@/lib/place/place-details'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { useI18n } from 'vue-i18n'
import { providePlaceTabs } from '@/composables/place/usePlaceTabs'
import { useSheetPeek } from '@/composables/sheet/useSheetPeek'
import { usePlaceBooking } from '@/composables/place/usePlaceBooking'

const props = defineProps<{
  place: Partial<Place> | null
  loading: boolean
  /** Shown from what the device saved, with no connection to load the rest. */
  offline?: boolean
}>()

const emit = defineEmits<{ retry: [] }>()

const { isOffline } = useConnectivity()

// The collapsed (peek) detent fits the header + actions + chips — everything
// below is revealed on expand. No-op on desktop / non-dynamic sheets.
const { peekRef } = useSheetPeek()

const router = useRouter()
const { toast } = useAppService()
const directionsService = useDirectionsService()

const imageLoading = ref(false)
const logoLoading = ref(false)
const imageError = ref(false)
const logoError = ref(false)
const placeImageLoaded = ref(false)
const brandLogoLoaded = ref(false)
const currentPhotoIndex = ref(0)

// Reset loading and error states when place changes
watch(
  () => props.place,
  newPlace => {
    if (newPlace) {
      const primaryPhoto = getPrimaryPhoto(newPlace)
      const logoPhoto = getLogoPhoto(newPlace)
      imageLoading.value = !!primaryPhoto && !placeImageLoaded.value
      logoLoading.value = !!logoPhoto && !brandLogoLoaded.value
      imageError.value = false
      logoError.value = false
      placeImageLoaded.value = false
      currentPhotoIndex.value = 0
    }
  },
)

const { t, te } = useI18n()
const route = useRoute()

const coordinates = computed(() => {
  if (!props.place?.geometry) return null
  return props.place.geometry.value.center
})

// ── Tabs ────────────────────────────────────────────────────────────────────
// Overview + Reviews are built-in; widgets that used to open a full sub-page
// (Related / Visits / Departures) register their own tab at runtime. The
// active tab lives in the URL as `?tab=` so it's shareable; we use `replace`
// so switching tabs doesn't pile up browser-history entries.
const { canReview } = useCanReviewPlace(toRef(props, 'place'))
const hasReviewsTab = computed(
  () => (props.place?.reviews?.length ?? 0) > 0 || canReview.value,
)

function setTab(id: string) {
  const tab = id === 'overview' ? undefined : id
  if ((route.query.tab ?? undefined) === tab) return
  router.replace({ query: { ...route.query, tab } })
}

const { tabs: widgetTabs } = providePlaceTabs({ activate: setTab })

const validTabIds = computed(() => [
  'overview',
  ...(hasReviewsTab.value ? ['reviews'] : []),
  ...widgetTabs.value.map((tab) => tab.id),
])
// Falls back to overview when the URL points at a tab that isn't present
// (yet) — a widget-contributed tab appears once its data loads, and a deep
// link activates it automatically as soon as it registers.
const activeTab = computed(() => {
  const q = route.query.tab
  const id = typeof q === 'string' ? q : 'overview'
  return validTabIds.value.includes(id) ? id : 'overview'
})
const showTabs = computed(
  () => hasReviewsTab.value || widgetTabs.value.length > 0,
)

// Opt the sheet into its "chrome bar" while the sticky tab bar is shown: this
// populates `--sheet-sticky-top` (so the tab bar docks below the drag handle /
// nav buttons / safe-area) and fades in an opaque backing under the chrome as
// you scroll. Mirrors the pinned-header pattern in Directions.vue. No-op on
// desktop (LeftSheet doesn't expose the injection).
const sheetChromeBar = inject<Ref<boolean> | null>('sheetChromeBar', null)
watch(
  showTabs,
  (on) => {
    if (sheetChromeBar) sheetChromeBar.value = on
  },
  { immediate: true },
)
onUnmounted(() => {
  if (sheetChromeBar) sheetChromeBar.value = false
})

// ── Sticky tab bar: detect scroll/pinned state + keep the active tab in view ─
const tabBarRef = ref<HTMLElement | null>(null)
// The backing behind the tab row fades in once the bar actually pins.
const stuck = ref(false)
let scrollRootEl: HTMLElement | null = null
let stuckRaf = 0

// Stuck exactly when the bar can rise no higher than its docked line — not
// merely when scrolling begins.
function measureStuck() {
  stuckRaf = 0
  const bar = tabBarRef.value
  if (!bar || !scrollRootEl) return
  const dockTop = parseFloat(getComputedStyle(bar).top) || 0
  const rootTop = scrollRootEl.getBoundingClientRect().top
  stuck.value = bar.getBoundingClientRect().top <= rootTop + dockTop + 0.5
}
function onRootScroll() {
  if (!stuckRaf) stuckRaf = requestAnimationFrame(measureStuck)
}
function attachStuck() {
  detachStuck()
  const bar = tabBarRef.value
  if (!bar) return
  scrollRootEl = findScrollAncestor(bar)
  scrollRootEl?.addEventListener('scroll', onRootScroll, { passive: true })
  measureStuck()
}
function detachStuck() {
  if (stuckRaf) {
    cancelAnimationFrame(stuckRaf)
    stuckRaf = 0
  }
  scrollRootEl?.removeEventListener('scroll', onRootScroll)
  scrollRootEl = null
  stuck.value = false
}

watch(
  showTabs,
  async (on) => {
    if (!on) {
      detachStuck()
      return
    }
    await nextTick()
    attachStuck()
  },
  { immediate: true },
)
onUnmounted(detachStuck)

// When the active tab changes, scroll the tab bar so the whole tab is visible.
watch(
  activeTab,
  async () => {
    await nextTick()
    const list = tabBarRef.value?.querySelector(
      '[role="tablist"]',
    ) as HTMLElement | null
    const active = list?.querySelector(
      '[data-state="active"]',
    ) as HTMLElement | null
    if (!list || !active) return
    const target =
      active.offsetLeft - (list.clientWidth - active.offsetWidth) / 2
    list.scrollTo({ left: Math.max(0, target), behavior: 'smooth' })
  },
  { immediate: true },
)

function editPlace() {
  const osm = props.place?.externalIds?.osm
  if (!osm) return
  const [type, id] = osm.split('/')
  router.push({ name: AppRoute.QUICK_EDIT_ELEMENT, params: { type, id } })
}

async function sharePlace() {
  const url = window.location.href
  const name = props.place?.name?.value ?? ''
  if (navigator.share) {
    try {
      await navigator.share({ url, title: name, text: name })
      return
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') return
    }
  }
  await navigator.clipboard.writeText(url)
  toast.info(t('sharing.publicLink.copied'))
}

function handleDirectionsClick() {
  if (!coordinates.value) return

  const waypoint = {
    lngLat: new LngLat(coordinates.value.lng, coordinates.value.lat),
    place: props.place,
  }

  directionsService.directionsTo(waypoint)
  router.push({ name: AppRoute.DIRECTIONS })
}

function handleDirectionsFromClick() {
  if (!coordinates.value) return

  const waypoint = {
    lngLat: new LngLat(coordinates.value.lng, coordinates.value.lat),
    place: props.place,
  }

  directionsService.directionsFrom(waypoint)
  router.push({ name: AppRoute.DIRECTIONS })
}

const { openExternalLink } = useExternalLink()
const { links: bookingLinks } = usePlaceBooking(() => props.place)
const optionalText = (key: string) => (te(key) ? t(key) : undefined)

const placeCommands = computed(() => {
  const place = props.place
  if (!place || props.loading) return []

  const command = (
    key: string,
    icon: ContextualCommand['icon'],
    action: () => void,
    extra: Partial<ContextualCommand> = {},
  ): ContextualCommand => ({
    id: `place.${key}`,
    name: t(`palette.commands.place.${key}.name`),
    description: optionalText(`palette.commands.place.${key}.description`),
    keywords: optionalText(`palette.commands.place.${key}.keywords`),
    icon,
    action,
    ...extra,
  })

  const phone = place.contactInfo?.phone?.value
  const website = placeWebsites(place)[0]
  const booking = bookingLinks.value[0]

  return [
    ...(coordinates.value
      ? [
          command('directions', ArrowDownToDotIcon, handleDirectionsClick, { hotkey: ['d'] }),
          command('directionsFrom', RouteIcon, handleDirectionsFromClick),
        ]
      : []),
    ...(phone
      ? [command('call', PhoneIcon, () => window.open(`tel:${phone}`, '_self'), { description: phone })]
      : []),
    ...(website
      ? [command('website', GlobeIcon, () => openExternalLink(website), { description: website })]
      : []),
    ...(booking
      ? [command('book', CalendarCheckIcon, () => openExternalLink(booking.url))]
      : []),
    command('share', ShareIcon, sharePlace),
    ...(place.externalIds?.osm ? [command('edit', PencilIcon, editPlace)] : []),
  ]
})

useContextualCommands(() => props.place?.name?.value, placeCommands)

function handlePlaceImageLoad() {
  placeImageLoaded.value = true
  imageLoading.value = false
}

function handleBrandLogoLoad() {
  brandLogoLoaded.value = true
  logoLoading.value = false
}

function handlePlaceImageError() {
  imageError.value = true
  imageLoading.value = false
}

function handleBrandLogoError() {
  logoError.value = true
  logoLoading.value = false
}
</script>

<template>
  <SheetPageHost>
    <PanelLayout>
      <template v-if="place">
        <div class="flex flex-col space-y-3">
          <!-- Peek region: the sheet's collapsed detent fits down to the
               bottom of this wrapper (header + actions). -->
          <div ref="peekRef" class="space-y-3">
            <slot name="header">
              <PlaceHeader
                :place="place"
                @close="router.push({ name: AppRoute.MAP })"
                @logoLoaded="handleBrandLogoLoad"
                @logoError="handleBrandLogoError"
              />
            </slot>

            <slot name="actions">
              <PlaceActions
                :place="place"
                @directions="handleDirectionsClick"
                @directionsFrom="handleDirectionsFromClick"
                @share="sharePlace"
                @edit="editPlace"
              />
            </slot>
          </div>

          <PlaceDisplayChips :place="place" />

          <UnmappedPlaceCard v-if="place.unmapped && !place.externalIds?.osm" :place="place" />

          <OfflineDataNotice v-if="offline" :text="t('offlineMaps.notice.place')" />

          <!-- Skeleton loaders while full data loads -->
          <template v-if="loading">
            <Skeleton
              class="ml-[-0.75rem] mr-[-0.75rem] w-[calc(100%+1.5rem)] h-48 rounded-lg"
            />
            <SkeletonText :lines="3" />
            <SkeletonText :lines="2" size="sm" />
          </template>

          <template v-else>
            <PlaceGallery
              class="ml-[-0.75rem] mr-[-0.75rem] w-[calc(100%+1.5rem)]"
              :place="place"
              @imageLoaded="handlePlaceImageLoad"
              @imageError="handlePlaceImageError"
            />

            <!-- The Overview content is always mounted (force-mount) so the
                 widgets inside it can register their tabs even while another
                 tab is active. The tab bar only appears once there's more than
                 the Overview tab, so sparse places read as a flat layout. -->
            <Tabs
              :model-value="activeTab"
              class="w-full"
              @update:model-value="(v) => setTab(String(v))"
            >
              <template v-if="showTabs">
                <!-- z-20 keeps this above the scrolling content but below the
                     sheet's nav buttons / drag handle (z-22+), so the backing
                     can reach up behind them. -->
                <div
                  ref="tabBarRef"
                  class="sticky z-20 -mx-3"
                  :style="{ top: 'var(--sheet-sticky-top, 3rem)' }"
                >
                  <!-- Solid backing behind the tab row once the bar pins. -->
                  <div
                    class="pointer-events-none absolute inset-x-0 bottom-0 bg-background transition-opacity duration-200 ease-out"
                    :style="{ top: 'calc(-1 * var(--sheet-sticky-top, 3rem))' }"
                    :class="stuck ? 'opacity-100' : 'opacity-0'"
                  />
                  <!-- overflow-y-hidden: the triggers' -mb-px underline overlap
                       is 1px of vertical overflow; without this, overflow-x-auto
                       promotes overflow-y to auto and shows a stray y-scrollbar. -->
                  <TabsList
                    variant="linear"
                    class="relative px-3 pt-2 overflow-x-auto overflow-y-hidden scrollbar-hidden"
                  >
                    <TabsTrigger variant="linear" value="overview">
                      {{ t('place.tabs.overview') }}
                    </TabsTrigger>
                    <TabsTrigger
                      v-if="hasReviewsTab"
                      variant="linear"
                      value="reviews"
                      :count="place.reviews?.length || null"
                    >
                      {{ t('place.tabs.reviews') }}
                    </TabsTrigger>
                    <TabsTrigger
                      v-for="tab in widgetTabs"
                      :key="tab.id"
                      variant="linear"
                      :value="tab.id"
                    >
                      {{ tab.label }}
                    </TabsTrigger>
                  </TabsList>
                </div>
              </template>

              <TabsContent
                value="overview"
                force-mount
                class="mt-3 space-y-3 data-[state=inactive]:hidden"
              >
                <PlaceBooking :place="place" />
                <DetailsList :place="place" />
                <PlaceVisitHistoryWidget :place="place" />
                <PlaceWidgets :place="place" />
                <PlaceCollections :place="place" />
                <BrandSeeAllChip :place="place" />
                <NearbyCategories :place="place" />
              </TabsContent>

              <TabsContent v-if="hasReviewsTab" value="reviews" class="mt-3">
                <ReviewsSection :place="place" expanded />
              </TabsContent>

              <TabsContent
                v-for="tab in widgetTabs"
                :key="tab.id"
                :value="tab.id"
                class="mt-3"
              >
                <component :is="tab.component" v-bind="tab.props" embedded />
              </TabsContent>
            </Tabs>

            <!-- Attribution stays outside the tabs so it's always visible. -->
            <PlaceSources :place="place" />
            <PlaceListings :place="place" />
          </template>
        </div>
      </template>

      <!-- Nothing to show: offline with no cached copy of this place, or a
           place that genuinely couldn't be loaded. Without this the panel
           rendered blank. -->
      <EmptyState
        v-else-if="!loading"
        :icon="MapPinOffIcon"
        :title="t('place.unavailable.title')"
        :description="t('place.unavailable.description')"
        :offline="isOffline"
        @retry="emit('retry')"
      />
    </PanelLayout>
  </SheetPageHost>
</template>

<style>
.snap-x::-webkit-scrollbar {
  display: none;
}
.snap-x {
  -ms-overflow-style: none;
  scrollbar-width: none;
}
</style>
