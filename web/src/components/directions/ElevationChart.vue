<script setup lang="ts">
import { computed, ref, watch, onMounted, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import { useUnits } from '@/composables/useUnits'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuRadioGroup,
  DropdownMenuRadioItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { Button } from '@/components/ui/button'
import {
  ChevronDownIcon,
  ArrowUpRightIcon,
  ArrowDownRightIcon,
} from 'lucide-vue-next'
import type { RouteEdgeSegment, TravelMode } from '@/types/directions.types'
import {
  type RouteProfileType,
  PROFILE_TABS,
  getEdgeCategory,
} from '@/lib/directions/route-profile-colors'
import { profileStats, profileSummary } from '@/lib/directions/route-profile-stats'
import {
  coloredProfilePaths,
  edgesForProfile,
  findEdgeIndex,
  elevationDomain,
  elevationProfile,
  type ChartDataPoint,
  type ColoredPath,
} from '@/lib/directions/elevation-profile'

interface Props {
  /** Index of this segment within the trip — used to scope map updates */
  segmentIndex: number
  geometry: Array<{ lat: number; lng: number; elevation?: number }>
  maxElevation?: number
  minElevation?: number
  edgeSegments?: RouteEdgeSegment[]
  /** Travel mode — controls which profile tabs are shown */
  mode?: TravelMode | string
  /** Shown inline with the summary title */
  totalElevationGain?: number
  totalElevationLoss?: number
  /** The tab to open on, when the mode's usual one is not wanted. */
  defaultProfile?: RouteProfileType
  /** Stretches shaded behind the profile, e.g. climbs. */
  bands?: ChartBand[]
  /** Index into `bands` drawn stronger than the rest. */
  highlightedBand?: number | null
  /** Hides the summary header, for a parent that shows its own. */
  bare?: boolean
}

export interface ChartBand {
  startDistance: number
  endDistance: number
  label?: string
}

const props = defineProps<Props>()
const emit = defineEmits<{
  (e: 'update:routeProfile', segmentIndex: number, profile: RouteProfileType | null): void
  /** Metres along the profile under the pointer, or null when it leaves. */
  (e: 'hover', distance: number | null): void
}>()
const { t } = useI18n()
const { formatDistance, formatElevation } = useUnits()
const formatGrade = (grade: number) => `${grade > 0 ? '+' : ''}${grade.toFixed(1)}%`

const visibleTabs = computed(() => {
  const m = props.mode || 'driving'
  const forMode = PROFILE_TABS.filter(tab => tab.modes.includes(m as TravelMode))
  return props.edgeSegments?.length ? forMode : forMode.filter(tab => tab.id === 'incline')
})

/** Pick the best default tab for the current mode */
function defaultProfileForMode(mode?: string): RouteProfileType {
  const available = visibleTabs.value.map(t => t.id)
  if (props.defaultProfile && available.includes(props.defaultProfile)) return props.defaultProfile
  // Cycling → stress first; others → first available (surface)
  if (mode === 'cycling' && available.includes('stress')) return 'stress'
  return available[0] || 'surface'
}

const activeProfile = ref<RouteProfileType>(defaultProfileForMode(props.mode))

// When mode or the data changes, reset to best default if current tab isn't available
watch(visibleTabs, (tabs) => {
  if (!tabs.some(t => t.id === activeProfile.value)) {
    activeProfile.value = defaultProfileForMode(props.mode)
  }
})

// Emit profile changes to parent (for map coloring sync).
// Scoped to this segment so multi-segment trips don't stomp each other.
watch(activeProfile, (profile) => {
  emit('update:routeProfile', props.segmentIndex, profile)
}, { immediate: true })

// Label of the currently-active profile tab (for the dropdown trigger)
const activeLabel = computed(
  () => {
    const tab = visibleTabs.value.find(tab => tab.id === activeProfile.value)
    return tab ? t(tab.labelKey) : ''
  },
)

const chartData = computed<ChartDataPoint[]>(() => elevationProfile(props.geometry))

const hasElevationData = computed(() =>
  chartData.value.length > 0 && chartData.value.some(d => d.elevation !== undefined),
)

const gradeEdges = computed(() => edgesForProfile('incline', props.edgeSegments, chartData.value))
const edgesFor = (profile: RouteProfileType) =>
  profile === 'incline' ? gradeEdges.value : (props.edgeSegments ?? [])
const profileEdges = computed(() => edgesFor(activeProfile.value))

const hasEdgeData = computed(() => profileEdges.value.length > 0)

const showChart = computed(() => hasElevationData.value || hasEdgeData.value)

const totalDistance = computed(() => {
  if (chartData.value.length === 0) return 0
  return chartData.value[chartData.value.length - 1].distance
})

const CHART_HEIGHT = 120

const yDomain = computed(() => elevationDomain(chartData.value))

const chartContainerRef = ref<HTMLElement | null>(null)
const containerWidth = ref(300)

let resizeObserver: ResizeObserver | null = null
let rafId: number | null = null

onMounted(() => {
  if (chartContainerRef.value) {
    containerWidth.value = chartContainerRef.value.clientWidth
    resizeObserver = new ResizeObserver((entries) => {
      for (const entry of entries) {
        containerWidth.value = entry.contentRect.width
      }
    })
    resizeObserver.observe(chartContainerRef.value)
  }
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  if (rafId !== null) cancelAnimationFrame(rafId)
})

function xScale(d: number): number {
  if (totalDistance.value === 0) return 0
  return (d / totalDistance.value) * containerWidth.value
}

function yScale(e: number): number {
  const [yMin, yMax] = yDomain.value
  const range = yMax - yMin
  if (range === 0) return CHART_HEIGHT / 2
  return CHART_HEIGHT - ((e - yMin) / range) * CHART_HEIGHT
}

const PRIMARY_COLOR = 'hsl(var(--primary))'

function getEdgeColorByIndex(idx: number): string {
  const edge = profileEdges.value[idx]
  if (!edge) return PRIMARY_COLOR
  const cat = getEdgeCategory(activeProfile.value, edge)
  if (cat.group === 'unknown') return PRIMARY_COLOR
  return cat.color
}

const coloredPaths = computed<ColoredPath[]>(() =>
  coloredProfilePaths(chartData.value, profileEdges.value, {
    x: xScale,
    y: yScale,
    height: CHART_HEIGHT,
    colorOf: getEdgeColorByIndex,
  }),
)

const mouseX = ref<number | null>(null)

interface HoveredProfileItem {
  label: string
  color: string
}

interface HoveredInfo {
  distance: number
  elevation: number
  /** One entry per visible profile tab (auto-generated) */
  profiles: HoveredProfileItem[]
}

const hoveredData = ref<HoveredInfo | null>(null)

/** Fixed-position coordinates for the teleported tooltip */
const tooltipPos = ref<{ x: number; y: number }>({ x: 0, y: 0 })

function onPointerMove(e: PointerEvent) {
  if (rafId !== null) return
  rafId = requestAnimationFrame(() => {
    rafId = null
    handlePointer(e)
  })
}

function handlePointer(e: PointerEvent) {
  const el = chartContainerRef.value
  if (!el || chartData.value.length === 0) return
  const rect = el.getBoundingClientRect()
  const x = Math.max(0, Math.min(e.clientX - rect.left, rect.width))
  mouseX.value = x

  // Store page-level position for the teleported tooltip
  tooltipPos.value = { x: e.clientX, y: rect.top }

  const distance = (x / rect.width) * totalDistance.value

  // Binary search for nearest data point
  const data = chartData.value
  let lo = 0, hi = data.length - 1
  while (lo < hi) {
    const mid = (lo + hi) >> 1
    if (data[mid].distance < distance) lo = mid + 1
    else hi = mid
  }
  const a = data[lo]
  const b = data[Math.max(0, lo - 1)]
  const nearest = Math.abs(a.distance - distance) <= Math.abs(b.distance - distance) ? a : b

  // Build profile items for every visible tab automatically
  const profiles: HoveredProfileItem[] = []

  for (const tab of visibleTabs.value) {
    const edges = edgesFor(tab.id)
    const seg = edges[findEdgeIndex(edges, distance)]
    if (!seg) continue
    const cat = getEdgeCategory(tab.id, seg)
    if (cat.group === 'unknown') continue
    const grade = tab.id === 'incline' && seg.averageSlope != null ? ` · ${formatGrade(seg.averageSlope)}` : ''
    profiles.push({ label: t(cat.labelKey) + grade, color: cat.color })
  }

  hoveredData.value = { distance, elevation: nearest.elevation, profiles }
  emit('hover', distance)
}

function onPointerLeave() {
  if (rafId !== null) {
    cancelAnimationFrame(rafId)
    rafId = null
  }
  mouseX.value = null
  hoveredData.value = null
  emit('hover', null)
}

const tooltipStyle = computed(() => {
  if (mouseX.value === null) return { display: 'none' }
  const vw = window.innerWidth
  const nearRight = tooltipPos.value.x > vw * 0.65
  return {
    position: 'fixed' as const,
    left: nearRight ? undefined : `${tooltipPos.value.x + 12}px`,
    right: nearRight ? `${vw - tooltipPos.value.x + 12}px` : undefined,
    // Anchor above the chart top edge
    bottom: `${window.innerHeight - tooltipPos.value.y + 8}px`,
    zIndex: 50,
    pointerEvents: 'none' as const,
  }
})

const activeStats = computed(() => profileStats(profileEdges.value, activeProfile.value))

const visibleBands = computed(() =>
  (props.bands ?? []).map((band, index) => {
    const x = xScale(band.startDistance)
    return { ...band, index, x, width: Math.max(1, xScale(band.endDistance) - x) }
  }),
)
const activeSummary = computed(() => profileSummary(activeStats.value, activeProfile.value, t))
</script>

<template>
  <div v-if="showChart" class="space-y-2">
    <!-- Summary header: title + elevation chips + (optional) profile dropdown -->
    <div
      v-if="!bare && (hasEdgeData || totalElevationGain || totalElevationLoss)"
      class="flex items-start justify-between gap-3"
    >
      <div class="min-w-0 flex-1">
        <div class="flex flex-wrap items-baseline gap-x-2.5 gap-y-0.5">
          <p v-if="hasEdgeData" class="text-sm font-medium text-foreground">
            {{ activeSummary }}
          </p>
          <span
            v-if="totalElevationGain"
            class="inline-flex items-baseline gap-0.5 text-xs text-muted-foreground"
          >
            <ArrowUpRightIcon class="size-3 self-center" />
            {{ formatElevation(totalElevationGain) }}
          </span>
          <span
            v-if="totalElevationLoss"
            class="inline-flex items-baseline gap-0.5 text-xs text-muted-foreground"
          >
            <ArrowDownRightIcon class="size-3 self-center" />
            {{ formatElevation(totalElevationLoss) }}
          </span>
        </div>
        <div v-if="hasEdgeData" class="mt-1 flex flex-wrap gap-x-3 gap-y-1">
          <div
            v-for="stat in activeStats.slice(0, 4)"
            :key="stat.key"
            class="flex items-center gap-1.5"
          >
            <span
              class="shrink-0 w-1.5 h-1.5 rounded-full"
              :style="{ backgroundColor: stat.color }"
            />
            <span class="text-[11px] text-muted-foreground leading-none">
              {{ stat.percentage }}% {{ t(stat.labelKey).toLowerCase() }}
            </span>
          </div>
        </div>
      </div>
      <DropdownMenu v-if="hasEdgeData && visibleTabs.length > 1">
        <DropdownMenuTrigger as-child>
          <Button variant="outline" size="sm" class="shrink-0 h-7 px-2.5 text-xs">
            {{ activeLabel }}
            <ChevronDownIcon class="size-3.5 ml-1 -mr-0.5" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end" class="w-44">
          <DropdownMenuRadioGroup v-model="activeProfile">
            <DropdownMenuRadioItem
              v-for="tab in visibleTabs"
              :key="tab.id"
              :value="tab.id"
            >
              {{ t(tab.labelKey) }}
            </DropdownMenuRadioItem>
          </DropdownMenuRadioGroup>
        </DropdownMenuContent>
      </DropdownMenu>
    </div>

    <!-- Chart area -->
    <!-- `isolate`: the badges and the hover rule inside stack against the
         chart, not against the page. Without it their z-20 tied with the
         sheet's sticky header and painted over it. -->
    <div
      v-if="hasElevationData"
      ref="chartContainerRef"
      class="relative isolate cursor-crosshair select-none touch-pan-y rounded-lg bg-muted/30 overflow-hidden"
      data-vaul-no-drag
      @pointerdown="handlePointer"
      @pointermove="onPointerMove"
      @pointerleave="onPointerLeave"
      @pointercancel="onPointerLeave"
      @pointerup="(e) => e.pointerType !== 'mouse' && onPointerLeave()"
    >
      <!-- SVG chart -->
      <svg
        :width="containerWidth"
        :height="CHART_HEIGHT"
        class="w-full block"
        :viewBox="`0 0 ${containerWidth} ${CHART_HEIGHT}`"
        preserveAspectRatio="none"
      >
        <rect
          v-for="band in visibleBands"
          :key="'band-' + band.index"
          :x="band.x"
          y="0"
          :width="band.width"
          :height="CHART_HEIGHT"
          class="fill-foreground transition-opacity"
          :opacity="band.index === highlightedBand ? 0.12 : 0.04"
        />
        <!-- Colored fill areas -->
        <path
          v-for="(seg, i) in coloredPaths"
          :key="'fill-' + i + '-' + activeProfile"
          :d="seg.fillD"
          :fill="seg.color"
          opacity="0.2"
        />
        <!-- Colored line segments -->
        <path
          v-for="(seg, i) in coloredPaths"
          :key="'line-' + i + '-' + activeProfile"
          :d="seg.d"
          :stroke="seg.color"
          stroke-width="2.5"
          fill="none"
          stroke-linejoin="round"
          stroke-linecap="round"
          vector-effect="non-scaling-stroke"
        />
      </svg>

      <div
        v-for="band in visibleBands"
        v-show="band.label && band.width >= 18"
        :key="'band-label-' + band.index"
        class="absolute top-1.5 z-10 -translate-x-1/2 pointer-events-none text-[10px] font-medium tabular-nums"
        :class="band.index === highlightedBand ? 'text-foreground' : 'text-muted-foreground'"
        :style="{ left: band.x + band.width / 2 + 'px' }"
      >
        {{ band.label }}
      </div>

      <!-- Floating Y-axis label -->
      <div class="absolute left-2 top-2 z-20 pointer-events-none">
        <div
          v-if="maxElevation !== undefined"
          class="px-2 py-0.5 bg-background/90 backdrop-blur-sm rounded-full text-[10px] text-foreground font-medium shadow-sm border"
        >
          {{ formatElevation(maxElevation) }}
        </div>
      </div>

      <!-- Floating X-axis labels -->
      <div class="absolute bottom-1.5 left-2 right-2 flex justify-between pointer-events-none z-20">
        <div class="px-2 py-0.5 bg-background/90 backdrop-blur-sm rounded-full text-[10px] text-foreground font-medium shadow-sm border">
          0
        </div>
        <div
          v-if="totalDistance > 0"
          class="px-2 py-0.5 bg-background/90 backdrop-blur-sm rounded-full text-[10px] text-foreground font-medium shadow-sm border"
        >
          {{ formatDistance(totalDistance) }}
        </div>
      </div>

      <!-- Crosshair line -->
      <div
        v-if="mouseX !== null"
        class="absolute top-0 bottom-0 w-px bg-foreground/25 pointer-events-none z-10"
        :style="{ left: mouseX + 'px' }"
      />
    </div>
  </div>

  <!-- Tooltip teleported to body so it's never clipped by parent overflow -->
  <Teleport to="body">
    <div
      v-if="hoveredData"
      :style="tooltipStyle"
    >
      <div class="bg-popover/95 backdrop-blur-sm border rounded-lg shadow-lg px-3 py-2 text-xs space-y-1 min-w-[120px]">
        <div class="flex items-center justify-between gap-4">
          <span class="text-muted-foreground">{{ formatDistance(hoveredData.distance) }}</span>
          <span class="font-medium">{{ formatElevation(hoveredData.elevation) }}</span>
        </div>
        <div
          v-for="(item, i) in hoveredData.profiles"
          :key="i"
          class="flex items-center gap-1.5"
        >
          <span class="w-1.5 h-1.5 rounded-full shrink-0" :style="{ backgroundColor: item.color }" />
          <span class="text-muted-foreground">{{ item.label }}</span>
        </div>
      </div>
    </div>
  </Teleport>
</template>
