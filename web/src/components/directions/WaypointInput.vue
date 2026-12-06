<script setup lang="ts">
import { isCoordinateLabel, waypointLabel } from '@/lib/directions/waypoint-label'
import draggable from 'vuedraggable'
import { computed, ref, watch, onMounted, onBeforeUnmount } from 'vue'
import { XIcon, PlusIcon, Check, LocateFixedIcon, ArrowUpDownIcon, GripVerticalIcon, ClockIcon, EllipsisVerticalIcon } from 'lucide-vue-next'
import WaypointTimePopover from './WaypointTimePopover.vue'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { Waypoint, type WaypointTimeConstraint } from '@/types/map.types'
import { useDirectionsService } from '@/services/directions/directions.service'
import { useDirectionsStore } from '@/stores/directions/directions.store'
import { legHandoffTimes } from '@/lib/directions/leg-times'
import { cascadeConstraints, stopWindows } from '@/lib/directions/leg-schedule'
import { legPick } from '@/lib/directions/leg-plan'
import { formatTimeRange } from '@/lib/directions/trip-display'
import TripLegChips from './TripLegChips.vue'
import {
  Combobox,
  ComboboxInput,
  ComboboxList,
  ComboboxEmpty,
  ComboboxGroup,
  ComboboxItem,
  ComboboxItemIndicator,
  ComboboxAnchor,
  ComboboxViewport,
} from '@/components/ui/combobox'
import { Place } from '@/types/place.types'
import { AutocompleteResult } from '@/types/search.types'
import { useSearchService } from '@/services/search/search.service'
import { useMapCamera } from '@/composables/map/useMapCamera'
import { useAbortController } from '@/composables/useAbortController'
import { cn } from '@/lib/utils'
import { useResponsive } from '@/composables/useResponsive'
import { useDebounceFn } from '@vueuse/core'
import { Spinner } from '@/components/ui/spinner'
import { autocompleteResultToPlace } from '@/lib/search/search-result'
import { useGeolocationService } from '@/services/device/geolocation.service'
import { useI18n } from 'vue-i18n'
import { PlaceCard } from '@/components/place/card'
import {
  autocompleteToDisplay,
  makePlaceDisplay,
  waypointToDisplay,
} from '@/services/place/place-display'
import { ItemIcon } from '@/components/ui/item-icon'
import { useThemeStore } from '@/stores/theme.store'
import { fuzzyFilter } from '@/lib/fuzzy-filter'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { frequentChipMeta, type FrequentType } from '@/lib/library/frequents'
import type { Bookmark } from '@/types/library.types'
import { storeToRefs } from 'pinia'
import { useArrivalPoints } from '@/composables/directions/useArrivalPoints'
import { useDestinationArrivals } from '@/composables/directions/useDestinationArrivals'
import { SHOWN_BEFORE_MORE, visibleArrivalPoints } from '@/lib/directions/arrival-points'
import { CURRENT_LOCATION_ID, hasUsableFix } from '@/lib/directions/current-location'

const searchService = useSearchService()
const mapCamera = useMapCamera()
const { coords, isSupported: isGeolocationSupported, resume } = useGeolocationService()
const { t } = useI18n()

const directionsService = useDirectionsService()
const directionsStore = useDirectionsStore()

/** For each row, the leg that arrives at it, while the trip is planned leg by leg. */
const legInto = computed(() => {
  let leg = -1
  return waypoints.value.map(wp => {
    if (!wp.lngLat) return null
    const plan = directionsStore.legPlans[leg++]
    if (!plan) return null
    const pick = legPick(plan)
    const status = pick
      ? formatTimeRange(new Date(pick.startTime), new Date(pick.endTime))
      : plan.status === 'waiting'
        ? t('directions.legs.whenReady')
        : plan.status === 'failed'
          ? t('directions.noTrips')
          : t('directions.legs.planning')
    return { index: leg - 1, status, pick }
  })
})

// When the chosen trip reaches each stop. Other trips reach it at other times.
const handoffTimes = computed(() => legHandoffTimes(directionsStore.journey))

/** Each stop's time. The origin's is the trip's departure, which the toolbar sets too. */
const constraints = computed<(WaypointTimeConstraint | null)[]>(() => waypoints.value.map((waypoint, i) => {
  if (i > 0) return waypoint.timeConstraint ?? null
  const departAt = directionsStore.departureTime
  return departAt ? { mode: 'departAfter', time: departAt } : null
}))

/** What each stop's time can be, given every leg around it. */
const windows = computed(() => stopWindows(directionsStore.journey, constraints.value))
const bookmarksStore = useBookmarksStore()
const themeStore = useThemeStore()
const { isMobileScreen } = useResponsive()

// Home / Work / School as quick destinations. A category can hold several
// places, so this lists every tagged bookmark by its own name, with the
// category (Home/Work/School) as the subtitle and its canonical icon.
const presetBookmarks = computed(() =>
  bookmarksStore.bookmarks
    .filter(b => b.frequentType)
    .map(b => ({ type: b.frequentType as FrequentType, bookmark: b })),
)

function presetToResult(entry: {
  type: FrequentType
  bookmark: Bookmark
}): AutocompleteResult {
  const { bookmark } = entry
  // Canonical types → fixed icon + "Home" subtitle; custom → own icon + address.
  const meta = frequentChipMeta(bookmark)
  return {
    id: bookmark.id,
    type: 'bookmark',
    title: bookmark.name,
    description: meta.labelKey ? t(meta.labelKey) : bookmark.address || '',
    icon: meta.icon,
    color: meta.color,
    lat: bookmark.lat,
    lng: bookmark.lng,
  }
}

const MIN_LOCATIONS = 2

const props = defineProps<{
  modelValue: Waypoint[]
}>()

const emit = defineEmits<{
  'update:modelValue': [value: Waypoint[]]
}>()

const waypoints = computed({
  get: () => props.modelValue,
  set: newValue => {
    emit('update:modelValue', newValue)
  },
})

const inputTexts = ref<string[]>([])
const userModifiedInputs = ref<Set<number>>(new Set())
const blurPhase = ref<Record<number, 'out' | 'wipe'>>({})

const SWAP_AT_MS = 100 // swap text while blur-out is still fading
const WIPE_IN_MS = 1300

const swapTimers = new Set<ReturnType<typeof setTimeout>>()

function swapLater(run: () => void, ms: number) {
  const timer = setTimeout(() => {
    swapTimers.delete(timer)
    run()
  }, ms)
  swapTimers.add(timer)
}

onBeforeUnmount(() => swapTimers.forEach(clearTimeout))

function triggerTextSwap(index: number, newText: string) {
  blurPhase.value[index] = 'out'

  swapLater(() => {
    // Swapped while the blur-out is still fading, so the two overlap.
    inputTexts.value[index] = newText
    blurPhase.value[index] = 'wipe'

    swapLater(() => {
      delete blurPhase.value[index]
    }, WIPE_IN_MS)
  }, SWAP_AT_MS)
}

watch(
  () => waypoints.value,
  newWaypoints => {
    inputTexts.value.length = newWaypoints.length

    newWaypoints.forEach((waypoint, index) => {
      // Only update input text if user hasn't manually modified it
      if (!userModifiedInputs.value.has(index)) {
        const newText = waypointLabel(waypoint)
        const oldText = inputTexts.value[index] || ''
        // Animate blur swap only when resolving a name from coordinates
        const isCoordText = isCoordinateLabel(oldText)
        if (newText && newText !== oldText && isCoordText) {
          triggerTextSwap(index, newText)
        } else {
          inputTexts.value[index] = newText
        }
      }
    })
  },
  { immediate: true, deep: true },
)

function clearWaypoint(index: number) {
  // Clear the input text
  inputTexts.value[index] = ''

  // Clear user-modified flag
  userModifiedInputs.value.delete(index)

  if (waypoints.value.length > MIN_LOCATIONS) {
    const newWaypoints = [...waypoints.value]
    newWaypoints.splice(index, 1)

    // Remove the corresponding input text
    inputTexts.value.splice(index, 1)

    // Update user-modified flags for remaining inputs
    const newUserModified = new Set<number>()
    userModifiedInputs.value.forEach(i => {
      if (i < index) {
        newUserModified.add(i)
      } else if (i > index) {
        newUserModified.add(i - 1)
      }
    })
    userModifiedInputs.value = newUserModified

    emit('update:modelValue', newWaypoints)
  } else {
    const newWaypoints = [...waypoints.value]
    newWaypoints[index] = { lngLat: null }
    emit('update:modelValue', newWaypoints)
  }
}

function addWaypoint() {
  inputTexts.value.push('')
  emit('update:modelValue', [...waypoints.value, { lngLat: null }])
}

/** The stop whose time control is open. */
const openTimePopoverIndex = ref<number | null>(null)

/** Opens the time control of the stop at this index among the filled-in ones. */
function openTime(stop: number) {
  let seen = -1
  openTimePopoverIndex.value = waypoints.value.findIndex(wp => wp.lngLat && ++seen === stop)
}

/**
 * Set one stop's time, then move whatever it made impossible.
 *
 * Pushing a stop later drags the ones after it along — a stop the rider
 * pinned to an earlier time is now unreachable, so it moves to the earliest
 * that still works rather than sitting there as a contradiction.
 */
function updateTimeConstraint(index: number, constraint: WaypointTimeConstraint | null) {
  const pending = [...constraints.value]
  pending[index] = constraint

  const settled = cascadeConstraints(directionsStore.journey, pending, index)
  directionsStore.departureTime = settled[0]?.time ?? null

  emit('update:modelValue', waypoints.value.map((waypoint, i) => (
    i === 0 || settled[i] === (waypoint.timeConstraint ?? null)
      ? waypoint
      : { ...waypoint, timeConstraint: settled[i] }
  )))
}

/** What a stop's time control needs — bound the same way in both layouts. */
function timeProps(index: number) {
  const count = waypoints.value.length
  return {
    modelValue: constraints.value[index],
    index,
    waypointCount: count,
    prevConstraint: constraints.value[index - 1] ?? null,
    nextConstraint: constraints.value[index + 1] ?? null,
    arrivesAt: handoffTimes.value.get(index) ?? null,
    earliest: windows.value[index]?.earliest ?? null,
    latest: windows.value[index]?.latest ?? null,
    label: inputTexts.value[index] || undefined,
    quiet: !!legInto.value[index],
  }
}

function selectPlace(index: number, place: Place) {
  const newWaypoints = [...waypoints.value]

  // Create waypoint with place and coordinates - all place types follow the same pattern
  newWaypoints[index] = {
    ...newWaypoints[index],
    place: place,
    lngLat: {
      lat: place.geometry.value.center.lat,
      lng: place.geometry.value.center.lng,
    },
  }

  emit('update:modelValue', newWaypoints)
  pickedHere.add(place.id)

  // Update input text to show the selected place name
  inputTexts.value[index] = waypointLabel(newWaypoints[index])

  // Clear user-modified flag since we're setting a system value
  userModifiedInputs.value.delete(index)
}

const autocompleteResults = ref<AutocompleteResult[]>([])
const isLoading = ref(false)
const currentQuery = ref('')
const { nextSignal } = useAbortController()

const { selectedMode } = storeToRefs(directionsStore)
const { pointsFor } = useArrivalPoints(autocompleteResults, selectedMode)
const expandedArrivals = ref(new Set<string>())

function arrivalRows(id: string) {
  return visibleArrivalPoints(pointsFor(id), expandedArrivals.value.has(id))
}

function showAllArrivals(event: Event, id: string) {
  event.preventDefault()
  expandedArrivals.value = new Set(expandedArrivals.value).add(id)
}

const destinationArrivals = useDestinationArrivals()
const openField = ref<number | null>(null)
/** Places chosen from these lists: the rider has already seen what they offer. */
const pickedHere = new Set<string>()
const autoOpened = new Set<string>()

/** An untouched destination lists where to arrive at its place instead of searching for its own name. */
function showsArrivalChoice(index: number) {
  return (
    index === destinationArrivals.index.value &&
    destinationArrivals.points.value.length > 0 &&
    !userModifiedInputs.value.has(index)
  )
}

/** The chosen point stays in view even when it sits past the fold. */
const destinationRows = computed(() => {
  const { parent, points, selectedId } = destinationArrivals
  const expanded = expandedArrivals.value.has(parent.value?.id ?? '')
    || points.value.slice(SHOWN_BEFORE_MORE).some(p => p.id === selectedId.value)
  return visibleArrivalPoints(points.value, expanded)
})

function setOpen(index: number, open: boolean) {
  if (open) openField.value = index
  else if (openField.value === index) openField.value = null
}

// A destination set from outside — the place page, a right-click — asks where
// at the airport once, the first time its places turn up.
watch(destinationArrivals.points, points => {
  const parentId = destinationArrivals.parent.value?.id
  const chosen = destinationArrivals.selectedId.value
  if (!parentId || !points.length || autoOpened.has(parentId)) return
  if (chosen && (pickedHere.has(chosen) || points.some(p => p.id === chosen))) return
  autoOpened.add(parentId)
  setOpen(destinationArrivals.index.value, true)
})

// Combined results with current location prepended if not already used and matches query
const combinedResults = computed(() => {
  // Drop any server autocomplete rows that duplicate a preset — we surface
  // presets ourselves with canonical labels/icons at the top.
  const presetIds = new Set(presetBookmarks.value.map(p => p.bookmark!.id))
  const results = autocompleteResults.value.filter(r => !presetIds.has(r.id))

  // Preset quick-destinations (Home / Work / School). Empty query shows all;
  // otherwise fuzzy-match by label/address.
  const query = currentQuery.value.trim()
  const presetResults = presetBookmarks.value.map(e =>
    presetToResult({ type: e.type, bookmark: e.bookmark }),
  )
  const shownPresets = query
    ? fuzzyFilter(presetResults, query, {
        keys: ['title', 'description'],
        threshold: -10000,
      })
    : presetResults
  results.unshift(...shownPresets)

  // Only add current location if it's not already used AND (query is empty OR fuzzy matches)
  if (!isCurrentLocationUsed.value) {
    const currentLocationResult = createCurrentLocationResult()
    if (currentLocationResult) {
      // Show current location if query is empty or if it fuzzy matches the query
      if (!currentQuery.value.trim()) {
        // Empty query - always show current location
        results.unshift(currentLocationResult)
      } else {
        // Non-empty query - check if it fuzzy matches current location
        const matches = fuzzyFilter(
          [currentLocationResult],
          currentQuery.value,
          {
            keys: ['title', 'description'],
            threshold: -10000, // Lower threshold to be more permissive
          },
        )
        if (matches.length > 0) {
          results.unshift(currentLocationResult)
        }
      }
    }
  }

  return results
})

// 150ms: barrelman's autocomplete now answers in ~20-40ms server-side, so the
// debounce only has to avoid firing on every keystroke rather than hide backend
// latency. nextSignal() cancels the previous request, which a shorter window
// makes essential: without it a slower earlier response could land after a
// newer one and overwrite the list with stale suggestions.
const getAutocomplete = useDebounceFn(async (index: number, value: string) => {
  currentQuery.value = value
  const signal = nextSignal()
  isLoading.value = true
  try {
    const { camera } = mapCamera
    const center = camera.value.center

    // Extract coordinates from various center formats
    const [lng, lat] = Array.isArray(center)
      ? center
      : 'lng' in center
        ? [center.lng, center.lat]
        : [center.lon, center.lat]

    const results = await searchService.getAutocompleteSuggestions(
      { query: value, lat, lng },
      signal,
    )
    // A cancelled request resolves to [] rather than rejecting, so assigning it
    // would blank the list the newer request is about to fill.
    if (signal.aborted) return
    autocompleteResults.value = results
  } finally {
    // Don't clear the spinner the request that superseded this one still needs.
    if (!signal.aborted) isLoading.value = false
  }
}, 150)

/**
 * Current location is not a place you can type, so the field shows it as a
 * chip rather than as text: a value the user chose, not a query they wrote.
 *
 * The chip stands in for the input's contents, so it holds only while the
 * field is empty — the first keystroke is the user replacing it, and the chip
 * gives way to what they are typing.
 */
function isCurrentLocationChip(index: number): boolean {
  return (
    waypoints.value[index]?.place?.id === CURRENT_LOCATION_ID &&
    !inputTexts.value[index]
  )
}

/**
 * The mark in front of each field: the stop's own POI glyph where it has one,
 * so a field holding a restaurant looks like the restaurant it will be on the
 * map and in the trip. Current location is the exception — the chip inside the
 * field already carries that mark, and drawing it twice on one row reads as
 * two different things.
 */
const waypointMarks = computed(() =>
  waypoints.value.map((waypoint, index) => {
    const { display, ownIcon } = waypointToDisplay(waypoint.place, {
      isDark: themeStore.isDark,
      t,
    })
    return {
      display,
      // The origin is the one field that isn't a place; everything else shows
      // a mark, its own glyph or the pin. Current location is the exception:
      // the chip inside the field already carries that mark.
      showGlyph:
        (ownIcon || index > 0) && waypoint.place?.id !== CURRENT_LOCATION_ID,
    }
  }),
)

const currentLocationDisplay = computed(() =>
  makePlaceDisplay({
    title: t('directions.currentLocation', 'Current location'),
    icon: 'Locate',
  }),
)

// Don't offer current location again while a field is already holding it.
const isCurrentLocationUsed = computed(() =>
  waypoints.value.some((_, index) => isCurrentLocationChip(index)),
)

// Create current location autocomplete result
const createCurrentLocationResult = (): AutocompleteResult | null => {
  if (
    !isGeolocationSupported.value || !hasUsableFix(coords.value)
  ) {
    return null
  }

  return {
    id: CURRENT_LOCATION_ID,
    type: 'current_location',
    title: t('directions.currentLocation', 'Current location'),
    description: t(
      'directions.useCurrentLocation',
      'Use your current location',
    ),
    lat: coords.value.latitude,
    lng: coords.value.longitude,
  }
}

onMounted(() => {
  // Request geolocation permissions early so current location is available
  if (isGeolocationSupported.value) {
    resume()
  }
})

const swapRotations = ref<Record<number, number>>({})

function swapAdjacentWaypoints(index: number) {
  swapRotations.value[index] = (swapRotations.value[index] || 0) + 180
  const newWaypoints = [...waypoints.value]
  ;[newWaypoints[index], newWaypoints[index + 1]] = [newWaypoints[index + 1], newWaypoints[index]]
  emit('update:modelValue', newWaypoints)
  const newTexts = [...inputTexts.value]
  ;[newTexts[index], newTexts[index + 1]] = [newTexts[index + 1], newTexts[index]]
  inputTexts.value = newTexts
}

function locateUser(index: number) {
  if (!isGeolocationSupported.value || !coords.value.latitude || !coords.value.longitude) return
  const result = createCurrentLocationResult()
  if (result) {
    selectPlace(index, autocompleteResultToPlace(result))
  }
}

defineExpose({
  clearWaypoint,
  openTime,
})
</script>

<template>
  <div class="relative flex flex-col gap-2">
    <draggable
      v-model="waypoints"
      :animation="200"
      handle=".handle"
      tag="div"
      class="relative flex flex-col gap-2"
    >
      <template #item="{ element, index }">
        <div class="relative flex items-center group">
          <div class="flex-1 relative">
            <!-- Connecting line between icons -->
            <div
              v-if="index < waypoints.length - 1"
              class="absolute left-[1.375rem] top-full w-px h-2 bg-border z-0"
            />

            <Combobox
              class="flex-1"
              ignore-filter
              :reset-search-term-on-select="false"
              :reset-search-term-on-blur="false"
              :open="openField === index"
              :open-on-click="showsArrivalChoice(index)"
              @update:open="open => setOpen(index, open)"
            >
              <ComboboxAnchor>
                <ComboboxInput
                  :placeholder="isCurrentLocationChip(index) ? '' : index === 0 ? $t('directions.from') : $t('directions.to')"
                  :model-value="inputTexts[index] || ''"
                  :class="blurPhase[index] === 'out' ? 'animate-blur-out' : blurPhase[index] === 'wipe' ? 'animate-wipe-in' : ''"
                  hide-search-icon
                  :wrapper-class="legInto[index] && 'rounded-b-none'"
                  @update:model-value="
                    value => {
                      inputTexts[index] = value
                      userModifiedInputs.add(index)
                      getAutocomplete(index, value)
                    }
                  "
                  @focus="
                    () => {
                      const currentValue = inputTexts[index] || ''
                      currentQuery = currentValue
                      getAutocomplete(index, currentValue)
                    }
                  "
                >
                  <template #prefix>
                    <div class="shrink-0 size-5 flex items-center justify-center handle cursor-grab active:cursor-grabbing relative">
                      <ItemIcon
                        v-if="waypointMarks[index]?.showGlyph"
                        :icon="waypointMarks[index].display.icon"
                        :icon-pack="waypointMarks[index].display.iconPack"
                        :color="waypointMarks[index].display.color"
                        :custom-color="waypointMarks[index].display.customColor"
                        :image-url="waypointMarks[index].display.imageUrl ?? undefined"
                        size="xs"
                        variant="solid"
                        shape="circle"
                        class="group-hover:opacity-0 transition-opacity"
                      />
                      <!-- Where the trip starts. Every other field holds a
                           place, and shows it. -->
                      <div
                        v-else
                        class="size-4 rounded-full bg-background border-[1.5px] border-foreground/60 group-hover:opacity-0 transition-opacity"
                      />
                      <GripVerticalIcon class="size-4 text-muted-foreground absolute opacity-0 group-hover:opacity-100 transition-opacity" />
                    </div>
                    <!-- Current location isn't typed text, so it sits in the
                         field as a chip rather than as a value that looks
                         editable. Typing replaces it; the caret is already
                         waiting after it. -->
                    <PlaceCard
                      v-if="isCurrentLocationChip(index)"
                      :display="currentLocationDisplay"
                      variant="chip"
                      size="xs"
                      icon-variant="ghost"
                      :navigate="false"
                      class="shrink-0 -ml-0.5 pointer-events-none"
                    />
                  </template>
                  <template #postfix>
                    <!-- Desktop: icon buttons hidden until row hover -->
                    <div v-if="!isMobileScreen" class="flex items-center -mr-1.5">
                      <!-- Active time badge stays visible without hover -->
                      <WaypointTimePopover
                        v-if="element.lngLat || constraints[index]"
                        v-bind="timeProps(index)"
                        :open="openTimePopoverIndex === index"
                        @update:open="v => openTimePopoverIndex = v ? index : null"
                        @update:model-value="c => updateTimeConstraint(index, c)"
                      />
                      <Button
                        v-if="!inputTexts[index]"
                        @click="locateUser(index)"
                        variant="ghost"
                        size="icon"
                        class="size-7 opacity-0 group-hover:opacity-100 transition-opacity"
                        :title="$t('directions.currentLocation')"
                      >
                        <LocateFixedIcon class="size-4" />
                      </Button>
                      <Button
                        @click="clearWaypoint(index)"
                        variant="ghost"
                        size="icon"
                        class="size-7 opacity-0 group-hover:opacity-100 transition-opacity"
                        :aria-label="$t('general.clear')"
                      >
                        <XIcon class="size-4" />
                      </Button>
                    </div>

                    <!-- Mobile: consolidated dropdown menu, always visible -->
                    <div v-else class="flex items-center -mr-1.5">
                      <!-- Time popover (rendered but trigger hidden — opened programmatically from menu) -->
                      <WaypointTimePopover
                        v-if="element.lngLat || constraints[index]"
                        v-bind="timeProps(index)"
                        :open="openTimePopoverIndex === index"
                        @update:open="v => { if (!v) openTimePopoverIndex = null }"
                        @update:model-value="c => updateTimeConstraint(index, c)"
                      />
                      <DropdownMenu>
                        <DropdownMenuTrigger as-child>
                          <Button
                            variant="ghost"
                            size="icon"
                            class="size-7"
                            :aria-label="$t('general.more')"
                          >
                            <EllipsisVerticalIcon class="size-4" />
                          </Button>
                        </DropdownMenuTrigger>
                        <DropdownMenuContent align="end" class="w-44">
                          <DropdownMenuItem
                            v-if="element.lngLat || constraints[index]"
                            @click="openTimePopoverIndex = index"
                          >
                            <ClockIcon class="size-4 mr-2" />
                            {{ constraints[index] ? $t('directions.waypointTime.editTime') : $t('directions.waypointTime.setTime') }}
                          </DropdownMenuItem>
                          <DropdownMenuItem
                            v-if="!inputTexts[index]"
                            @click="locateUser(index)"
                          >
                            <LocateFixedIcon class="size-4 mr-2" />
                            {{ $t('directions.currentLocation') }}
                          </DropdownMenuItem>
                          <DropdownMenuSeparator v-if="element.lngLat || !inputTexts[index]" />
                          <DropdownMenuItem @click="clearWaypoint(index)">
                            <XIcon class="size-4 mr-2" />
                            {{ $t('general.clear') }}
                          </DropdownMenuItem>
                        </DropdownMenuContent>
                      </DropdownMenu>
                    </div>
                  </template>
                </ComboboxInput>
              </ComboboxAnchor>
              <!-- How this stop is reached: the trip chosen for the way here, and the button that lists the others. -->
              <button
                v-if="legInto[index]"
                type="button"
                class="relative -mt-px flex h-8 w-full items-center gap-2 rounded-b-md border border-input px-3 pl-10 text-xs tabular-nums transition-colors"
                :class="directionsStore.activeLeg === legInto[index]!.index
                  ? 'bg-accent font-medium text-foreground before:absolute before:inset-y-2 before:left-0 before:w-0.5 before:rounded-full before:bg-primary'
                  : 'bg-muted/40 text-muted-foreground hover:bg-muted'"
                :aria-pressed="directionsStore.activeLeg === legInto[index]!.index"
                @click="directionsStore.activeLeg = legInto[index]!.index"
              >
                <TripLegChips
                  v-if="legInto[index]!.pick"
                  :segments="legInto[index]!.pick!.segments"
                  class="min-w-0 flex-1 !flex-nowrap overflow-hidden"
                />
                <span :class="legInto[index]!.pick ? 'shrink-0' : 'flex-1 text-left'">{{ legInto[index]!.status }}</span>
              </button>

              <ComboboxList>
                <ComboboxViewport class="max-h-[min(28rem,60dvh)]">
                <ComboboxGroup v-if="showsArrivalChoice(index) && destinationArrivals.parent.value">
                  <ComboboxItem
                    class="p-0"
                    :value="destinationArrivals.parent.value"
                    @select="selectPlace(index, destinationArrivals.parent.value)"
                  >
                    <PlaceCard
                      :place="destinationArrivals.parent.value"
                      variant="plain"
                      size="sm"
                      density="compact"
                      icon-variant="ghost"
                      :navigate="false"
                      class="flex-1 min-w-0"
                    />
                    <Check
                      v-if="destinationArrivals.selectedId.value === destinationArrivals.parent.value.id"
                      class="mr-2 size-4"
                    />
                  </ComboboxItem>
                  <ComboboxItem
                    v-for="point in destinationRows.shown"
                    :key="point.id"
                    class="ml-7 p-0"
                    :value="point"
                    @select="selectPlace(index, point)"
                  >
                    <PlaceCard
                      :place="point"
                      variant="plain"
                      size="xs"
                      subtitle=""
                      icon-variant="ghost"
                      :navigate="false"
                      class="flex-1 min-w-0"
                    />
                    <Check v-if="destinationArrivals.selectedId.value === point.id" class="mr-2 size-4" />
                  </ComboboxItem>
                  <ComboboxItem
                    v-if="destinationRows.hidden"
                    class="ml-7 py-1 text-xs text-muted-foreground"
                    value="more:destination"
                    @select="(event: Event) => showAllArrivals(event, destinationArrivals.parent.value!.id)"
                  >
                    {{ $t('directions.moreArrivalPoints', { count: destinationRows.hidden }) }}
                  </ComboboxItem>
                </ComboboxGroup>

                <template v-else>
                  <div
                    v-if="isLoading && combinedResults.length === 0"
                    class="flex items-center justify-center p-4"
                  >
                    <Spinner class="h-4 w-4" />
                  </div>

                  <ComboboxEmpty v-else-if="!isLoading && combinedResults.length === 0">
                    {{ $t('directions.noResults') }}
                  </ComboboxEmpty>

                  <ComboboxGroup v-if="!isLoading || combinedResults.length > 0">
                    <template v-for="result in combinedResults" :key="result.id">
                      <ComboboxItem
                        class="p-0"
                        :value="autocompleteResultToPlace(result)"
                        @select="selectPlace(index, autocompleteResultToPlace(result))"
                      >
                        <PlaceCard
                          :display="autocompleteToDisplay(result, { isDark: themeStore.isDark })"
                          variant="plain"
                          size="sm"
                          density="compact"
                          icon-variant="ghost"
                          :navigate="false"
                          class="flex-1 min-w-0"
                        />

                        <ComboboxItemIndicator>
                          <Check :class="cn('mr-2 h-4 w-4')" />
                        </ComboboxItemIndicator>
                      </ComboboxItem>

                      <!-- Somewhere more precise inside it: an airport's
                           terminals, a campus's parking -->
                      <ComboboxItem
                        v-for="point in arrivalRows(result.id).shown"
                        :key="point.id"
                        class="ml-7 p-0"
                        :value="point"
                        @select="selectPlace(index, point)"
                      >
                        <PlaceCard
                          :place="point"
                          variant="plain"
                          size="xs"
                          subtitle=""
                          icon-variant="ghost"
                          :navigate="false"
                          class="flex-1 min-w-0"
                        />
                      </ComboboxItem>
                      <ComboboxItem
                        v-if="arrivalRows(result.id).hidden"
                        class="ml-7 py-1 text-xs text-muted-foreground"
                        :value="`more:${result.id}`"
                        @select="(event: Event) => showAllArrivals(event, result.id)"
                      >
                        {{ $t('directions.moreArrivalPoints', { count: arrivalRows(result.id).hidden }) }}
                      </ComboboxItem>
                    </template>
                  </ComboboxGroup>
                </template>
                </ComboboxViewport>
              </ComboboxList>
            </Combobox>

          </div>

          <!-- Swap button between adjacent inputs -->
          <Button
            v-if="index < waypoints.length - 1"
            variant="outline"
            size="icon-sm"
            class="absolute -bottom-4 left-8 z-10 rounded-full size-7 bg-background shadow-sm opacity-0 group-hover:opacity-100 transition-opacity"
            @click.stop="swapAdjacentWaypoints(index)"
            :title="$t('directions.swap')"
          >
            <ArrowUpDownIcon class="size-3.5 transition-transform duration-300" :style="{ transform: `rotate(${swapRotations[index] || 0}deg)` }" />
          </Button>
        </div>
      </template>
    </draggable>
  </div>

  <div class="-mt-1">
    <Button
      variant="outline"
      :icon="PlusIcon"
      @click="addWaypoint()"
      class="w-full h-10"
    >
      {{ $t('directions.addStop') }}
    </Button>
  </div>
</template>
