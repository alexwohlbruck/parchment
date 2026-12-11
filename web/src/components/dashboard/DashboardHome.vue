<script setup lang="ts">
import RemoveRecentButton from '@/components/recents/RemoveRecentButton.vue'
import {
  computed,
  inject,
  ref,
  watch,
  nextTick,
  onMounted,
  onUnmounted,
} from 'vue'
import { storeToRefs } from 'pinia'
import { useThemeStore } from '@/stores/theme.store'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { useCollectionsStore } from '@/stores/library/collections.store'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useCanvasesStore } from '@/stores/library/canvases.store'
import { useRecentsStore } from '@/stores/recents.store'
import { useAskStore } from '@/stores/ask.store'
import { useAskService } from '@/services/ask/ask.service'
import { isAskOffered } from '@/lib/ask/ask-access'
import { useResponsive } from '@/composables/useResponsive'
import DashboardTile from '@/components/dashboard/DashboardTile.vue'
import { useTileStatuses } from '@/composables/dashboard/useTileStatuses'
import IntegrationHealthDot from '@/components/integrations/IntegrationHealthDot.vue'
import { AppRoute } from '@/router/app-route'
import type { ThemeColor } from '@/lib/color/theme-color'
import { recentPlaceIdentity, recentSearchIdentity } from '@/lib/recents/recent-entries'
import { capitalize } from '@/lib/string'
import CommandPalette from '@/components/command/CommandPalette.vue'
import FrequentPlacesRow from '@/components/library/bookmarks/FrequentPlacesRow.vue'
import { appEventBus } from '@/lib/event-bus'
import { findScrollAncestor } from '@/lib/scroll-ancestor'
import { recentSubtitle } from '@/lib/recents/recent-subtitle'
import { useSheetPeek } from '@/composables/sheet/useSheetPeek'
import { HOME_SHEET_EXPAND, HOME_SHEET_MINIMIZE } from '@/lib/sheet/sheet-context'
import { PlaceCard } from '@/components/place/card'
import { SectionHeader } from '@/components/ui/section-header'
import {
  recentPlaceToDisplay,
  recentSearchToDisplay,
  type PlaceDisplay,
} from '@/services/place/place-display'

const router = useRouter()
const { t } = useI18n()
const { isDark } = storeToRefs(useThemeStore())
const collectionsStore = useCollectionsStore()
const layersStore = useLayersStore()
const canvasesStore = useCanvasesStore()
const recentsStore = useRecentsStore()
const { places: recentPlaces, searches: recentSearches } = storeToRefs(recentsStore)
const { isMobileScreen } = useResponsive()
const askStore = useAskStore()
useAskService().loadAccess().catch(() => null)
const tileStatus = useTileStatuses()

const minimizeSheet = inject(HOME_SHEET_MINIMIZE, () => {})
const expandSheet = inject(HOME_SHEET_EXPAND, () => {})
const emit = defineEmits<{ 'update:palette-focused': [value: boolean] }>()

// The home sheet's middle detent rests just below the library.
const { peekRef: libraryRef } = useSheetPeek()
const paletteRef = ref<InstanceType<typeof CommandPalette> | null>(null)
const paletteFocused = ref(false)

defineExpose({ exitSearch: () => paletteRef.value?.resetPalette() })

function onPaletteResults(visible: boolean) {
  paletteFocused.value = visible
  emit('update:palette-focused', visible)
}

const handlePaletteFocus = () => {
  paletteRef.value?.focusInput()
}

onMounted(() => {
  appEventBus.on('palette:focus', handlePaletteFocus)
  recentsStore.ensurePlacesHydrated()
  recentsStore.ensureSearchesHydrated()
})

onUnmounted(() => {
  appEventBus.off('palette:focus', handlePaletteFocus)
})

/**
 * Recents infinite scroll. The E2EE blob is fully decrypted in memory, so
 * "loading more" is just revealing more of the array — pages exist only to
 * keep the initial dashboard render short.
 *
 * The scroll surface belongs to the host sheet, and this listens to it
 * directly — deliberately, because the two tidier-looking options both fail
 * here. A sentinel at the end of the list only enters view on the sheet's very
 * last pixel of scroll, and not at all once the list has trailing padding.
 * `useInfiniteScroll` never binds to a scroll element that resolves after
 * mount, so it sat silent through every scroll in Firefox.
 */
const RECENTS_PAGE_SIZE = 10
const RECENTS_LOAD_MARGIN = 200
const visibleRecentsCount = ref(RECENTS_PAGE_SIZE)

/** A row in the recents list — either kind, already adapted for rendering. */
interface RecentItem {
  key: string
  display: PlaceDisplay
  subtitle: string
}

/**
 * Searches and viewed places in one list, newest first — the same merge the
 * palette's Recents section does. The two surfaces read the same history, so
 * showing places here and both kinds there made a category or query you just
 * ran look like it was never recorded.
 */
const recentItems = computed<RecentItem[]>(() =>
  [
    ...recentPlaces.value.map(place => ({
      key: recentPlaceIdentity(place),
      at: place.at,
      display: recentPlaceToDisplay(place, { isDark: isDark.value }),
      subtitle: recentSubtitle(place.subtitle, place.at),
    })),
    ...recentSearches.value.map(search => ({
      key: recentSearchIdentity(search),
      at: search.at,
      display: recentSearchToDisplay(search, { isDark: isDark.value }),
      subtitle: recentSubtitle(null, search.at),
    })),
  ].sort((a, b) => b.at - a.at),
)

const visibleRecents = computed(() =>
  recentItems.value.slice(0, visibleRecentsCount.value),
)
const hasMoreRecents = computed(
  () => visibleRecentsCount.value < recentItems.value.length,
)

const rootEl = ref<HTMLElement | null>(null)
let scrollEl: HTMLElement | null = null

/**
 * Reveal the next page once the sheet is scrolled within `RECENTS_LOAD_MARGIN`
 * of its end, then re-check: a page that doesn't make the sheet scrollable
 * would otherwise leave no way to ask for the one after it.
 *
 * Paging a hidden list would page all of it — the palette covers this section,
 * and a covered sheet has nothing to scroll, which reads as "at the end".
 */
function revealMore(margin: number) {
  if (!scrollEl || paletteFocused.value || !hasMoreRecents.value) return
  const remaining =
    scrollEl.scrollHeight - scrollEl.clientHeight - scrollEl.scrollTop
  if (remaining > margin) return
  visibleRecentsCount.value += RECENTS_PAGE_SIZE
  nextTick(() => revealMore(margin))
}

const onSheetScroll = () => revealMore(RECENTS_LOAD_MARGIN)
/** Margin 0, so a sheet the user can already scroll keeps its first page. */
const fillUnscrollableSheet = () => nextTick(() => revealMore(0))

onMounted(() => {
  scrollEl = findScrollAncestor(rootEl.value)
  scrollEl?.addEventListener('scroll', onSheetScroll, { passive: true })
  fillUnscrollableSheet()
})

onUnmounted(() => scrollEl?.removeEventListener('scroll', onSheetScroll))

// Recents decrypt asynchronously, so the list usually lands after mount — and
// each kind lands on its own, so this watches the merged result.
watch(recentItems, fillUnscrollableSheet)

const libraryTabs = computed(() => [
  {
    id: 'collections',
    icon: 'FolderOpen',
    color: 'cobalt' as ThemeColor,
    route: AppRoute.LIBRARY_COLLECTIONS,
    label: capitalize(t('library.entities.collections.title.plural')),
    count: collectionsStore.collections.length || undefined,
    status: tileStatus.library('collections'),
  },
  {
    id: 'routes',
    icon: 'Route',
    color: 'forest' as ThemeColor,
    route: AppRoute.LIBRARY_ROUTES,
    label: capitalize(t('library.entities.routes.title.plural')),
    status: tileStatus.library('routes'),
  },
  {
    id: 'layers',
    icon: 'Layers3',
    color: 'coral' as ThemeColor,
    route: AppRoute.LIBRARY_LAYERS,
    label: capitalize(t('library.entities.layers.title.plural')),
    count: layersStore.userLayers.length || undefined,
  },
  {
    id: 'canvases',
    icon: 'Map',
    color: 'iris' as ThemeColor,
    route: AppRoute.LIBRARY_CANVASES,
    label: capitalize(t('library.entities.canvases.title.plural')),
    count: canvasesStore.canvases.length || undefined,
    status: tileStatus.library('canvases'),
  },
])

function navigateTo(path: string) {
  minimizeSheet()
  router.push(path)
}

function navigateToRoute(routeName: AppRoute) {
  minimizeSheet()
  router.push({ name: routeName })
}

/** A question still running, or answered while Ask was closed, reopens its conversation. */
function openAsk() {
  const current = askStore.current
  minimizeSheet()
  if (current && tileStatus.ask.value) {
    router.push({ name: AppRoute.ASK, query: { q: current.question, ...(current.skill && { skill: current.skill }) } })
  } else {
    router.push({ name: AppRoute.ASK })
  }
}
</script>

<template>
  <!-- min-h-full + shrink-0, never h-full: the sheet is a flex column, so a
       shrinkable child gets squeezed back to the sheet's height while the list
       grows past it. The content then spills out of its own box and every
       trailing padding lands above the last card instead of below it. -->
  <div ref="rootEl" class="flex flex-col min-h-full shrink-0 pb-6">
    <div class="space-y-4 flex-1">
      <!-- Inline command palette -->
      <div class="relative rounded-xl bg-card">
        <CommandPalette
          ref="paletteRef"
          search-on-open
          fill
          @input-focused="expandSheet"
          @update:results="onPaletteResults"
        />
      </div>

      <div v-show="!paletteFocused" class="space-y-6">
      <!-- Library Section -->
      <div ref="libraryRef">
        <SectionHeader size="lg" :title="t('library.title')" class="mb-1.5 px-1" />

        <div class="grid grid-cols-2 gap-2">
          <DashboardTile
            v-for="tab in libraryTabs"
            :key="tab.id"
            :icon="tab.icon"
            :color="tab.color"
            :label="tab.label"
            :detail="tab.count"
            :status="tab.status"
            @click="navigateToRoute(tab.route)"
          />
        </div>

        <!-- Home / Work / School quick places -->
        <FrequentPlacesRow class="mt-2" :inset="isMobileScreen ? 8 : 12" />
      </div>

      <!-- Navigation Section (mobile only) -->
      <div v-if="isMobileScreen">
        <SectionHeader size="lg" :title="t('navigation.title')" class="mb-1.5 px-1" />
        <div class="grid grid-cols-2 gap-2">
          <DashboardTile icon="Navigation" color="forest" :label="t('directions.title')" @click="navigateTo('/directions')" />
          <DashboardTile
            v-if="isAskOffered(askStore.access)"
            icon="MessageCircleQuestion"
            color="teal"
            :label="t('ask.title')"
            :status="tileStatus.ask.value"
            @click="openAsk"
          />
          <DashboardTile
            icon="Telescope"
            color="violet"
            :label="t('lookout.title')"
            :status="tileStatus.lookout.value"
            @click="navigateTo('/lookout')"
          />
          <DashboardTile icon="History" color="amber" :label="t('timeline.title')" @click="navigateTo('/timeline')" />
          <DashboardTile
            icon="CloudDownload"
            color="cobalt"
            :label="t('offlineMaps.title')"
            :status="tileStatus.offlineMaps.value"
            @click="navigateTo('/offline-maps')"
          />
          <DashboardTile icon="Settings" color="parchment" :label="t('settings.title')" @click="navigateTo('/settings')">
            <IntegrationHealthDot class="ml-auto" />
          </DashboardTile>
        </div>
      </div>

      <!-- Recent searches and viewed places, interleaved newest-first -->
      <div v-if="recentItems.length > 0">
        <SectionHeader size="lg" :title="t('general.recents')" class="mb-1.5 px-1" />
        <div class="space-y-2">
          <PlaceCard
            v-for="item in visibleRecents"
            :key="item.key"
            :display="item.display"
            variant="row"
            size="sm"
            icon-variant="ghost"
            :subtitle="item.subtitle"
            @click="minimizeSheet()"
          >
            <template #trailing>
              <RemoveRecentButton :identity="item.key" />
            </template>
          </PlaceCard>
        </div>
      </div>
      </div>
    </div>
  </div>
</template>
