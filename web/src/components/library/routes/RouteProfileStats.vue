<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { useUnits } from '@/composables/useUnits'
import { elevationRange, maxGrade, type ChartDataPoint } from '@/lib/directions/elevation-profile'
import { surfaceBreakdown, type SurfaceKind } from '@/lib/directions/surface-breakdown'
import type { RouteEdge } from '@/types/routes.types'

const props = defineProps<{
  profile: ChartDataPoint[]
  edges: RouteEdge[]
  /** Metres. */
  total: number
}>()

const { t } = useI18n()
const { formatElevation } = useUnits()

const range = computed(() => elevationRange(props.profile))
const steepest = computed(() => maxGrade(props.profile))
const surfaces = computed(() => surfaceBreakdown(props.edges, props.total))

const figures = computed(() => {
  if (!range.value) return []
  return [
    { label: t('library.routeInsights.highest'), value: formatElevation(range.value.max) },
    { label: t('library.routeInsights.lowest'), value: formatElevation(range.value.min) },
    { label: t('library.routeInsights.steepest'), value: `${Math.round(steepest.value)}%` },
  ]
})

const SURFACE_CLASS: Record<SurfaceKind, string> = {
  paved: 'bg-foreground/70',
  unpaved: 'bg-amber-500',
  unknown: 'bg-muted-foreground/25',
}

const percent = (share: number) => `${Math.max(1, Math.round(share * 100))}%`
const shareLabel = (kind: SurfaceKind, share: number) =>
  t('library.routeInsights.share', {
    percent: percent(share),
    surface: t(`library.routeInsights.surfaces.${kind}`).toLowerCase(),
  })
</script>

<template>
  <div v-if="figures.length || surfaces.length" class="space-y-3">
    <dl v-if="figures.length" class="grid grid-cols-3 gap-2">
      <div v-for="figure in figures" :key="figure.label" class="min-w-0">
        <dt class="text-[11px] text-muted-foreground">{{ figure.label }}</dt>
        <dd class="text-sm font-medium tabular-nums truncate">{{ figure.value }}</dd>
      </div>
    </dl>

    <div v-if="surfaces.length" class="space-y-1.5">
      <div class="flex h-1.5 overflow-hidden rounded-full gap-px" role="img" :aria-label="surfaces.map(s => shareLabel(s.kind, s.share)).join(', ')">
        <div
          v-for="surface in surfaces"
          :key="surface.kind"
          :class="SURFACE_CLASS[surface.kind]"
          :style="{ width: `${surface.share * 100}%` }"
        />
      </div>
      <div class="flex flex-wrap gap-x-3 gap-y-1 text-[11px] text-muted-foreground">
        <span v-for="surface in surfaces" :key="surface.kind" class="inline-flex items-center gap-1.5">
          <span class="size-1.5 rounded-full" :class="SURFACE_CLASS[surface.kind]" />
          <span class="tabular-nums">{{ shareLabel(surface.kind, surface.share) }}</span>
        </span>
      </div>
    </div>
  </div>
</template>
