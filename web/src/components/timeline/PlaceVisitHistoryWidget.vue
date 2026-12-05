<script setup lang="ts">
import { computed, markRaw, onBeforeUnmount, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { HistoryIcon, ChevronRightIcon } from 'lucide-vue-next'
import PlaceSection from '@/components/place/details/PlaceSection.vue'
import { Skeleton } from '@/components/ui/skeleton'
import { usePlaceVisitHistory } from '@/composables/timeline/usePlaceVisitHistory'
import { usePlaceTabs } from '@/composables/place/usePlaceTabs'
import PlaceVisitHistoryTab from '@/components/timeline/PlaceVisitHistoryTab.vue'
import type { Place } from '@/types/place.types'

const props = defineProps<{
  place: Partial<Place>
}>()

const { t } = useI18n()
const { register, unregister, activate } = usePlaceTabs()

const { data, loading, lastVisitLabel, firstVisitLabel, totalDurationLabel } = usePlaceVisitHistory(() => props.place)

const hasContent = computed(() => (data.value?.totalVisits ?? 0) > 0)

const TAB_ID = 'visits'
watch(
  hasContent,
  (has) => {
    if (has) {
      register({
        id: TAB_ID,
        label: t('place.tabs.visits'),
        component: markRaw(PlaceVisitHistoryTab),
        props: { place: props.place },
        order: 30,
      })
    } else {
      unregister(TAB_ID)
    }
  },
  { immediate: true },
)
onBeforeUnmount(() => unregister(TAB_ID))

function openFullHistory() {
  activate(TAB_ID)
}
</script>

<template>
  <Skeleton v-if="loading" class="rounded-lg" style="min-height: 120px" />

  <PlaceSection v-else-if="hasContent">
    <template #main>
      <button
        type="button"
        class="w-full text-left flex items-start gap-3 group"
        @click="openFullHistory"
      >
        <div
          class="shrink-0 w-9 h-9 rounded-full bg-primary/10 text-primary flex items-center justify-center"
        >
          <HistoryIcon class="w-4.5 h-4.5" />
        </div>
        <div class="flex-1 min-w-0">
          <div class="flex items-center justify-between gap-2">
            <span class="font-semibold text-sm leading-snug">
              <template v-if="data!.totalVisits === 1">
                You've visited once
              </template>
              <template v-else>
                You've visited {{ data!.totalVisits }} times
              </template>
            </span>
            <ChevronRightIcon class="w-4 h-4 shrink-0 text-muted-foreground group-hover:text-foreground transition-colors" />
          </div>
          <div class="text-xs text-muted-foreground mt-0.5 tabular-nums">
            <template v-if="lastVisitLabel">Last visit {{ lastVisitLabel }}</template>
            <template v-if="firstVisitLabel && data!.totalVisits > 1">
              <span class="text-muted-foreground/40 mx-1">·</span>
              Since {{ firstVisitLabel }}
            </template>
            <span class="text-muted-foreground/40 mx-1">·</span>
            {{ totalDurationLabel }} total
          </div>
        </div>
      </button>
    </template>
  </PlaceSection>
</template>
