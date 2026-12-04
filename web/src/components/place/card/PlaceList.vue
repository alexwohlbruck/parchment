<script setup lang="ts">
import PlaceListItem from './PlaceListItem.vue'
import type { Place } from '@/types/place.types'
import { PlaceCardSkeleton } from '@/components/place/card'
import { SkeletonList } from '@/components/ui/skeleton'
import { EmptyState } from '@/components/ui/empty-state'
import { SectionHeader } from '@/components/ui/section-header'
import { SearchXIcon } from 'lucide-vue-next'
import { useI18n } from 'vue-i18n'

const props = withDefaults(defineProps<{
  places: Place[]
  loading?: boolean
  showIcon?: boolean
  /** The list is empty because the app is offline, not because the search found nothing. */
  offline?: boolean
  /** A heading placed above the place at `index`, splitting the list in two. */
  sectionBreak?: { index: number; title: string } | null
}>(), {
  showIcon: true,
  offline: false,
})

const emit = defineEmits<{
  'place-hover': [placeId: string]
  'place-leave': []
  retry: []
}>()

const { t } = useI18n()
</script>

<template>
  <div class="w-full">
    <!-- Skeleton loading cards -->
    <SkeletonList v-if="loading" :count="6" v-slot="{ index }">
      <PlaceCardSkeleton :seed="index" />
    </SkeletonList>

    <EmptyState
      v-else-if="places.length === 0"
      :icon="SearchXIcon"
      :title="t('place.list.empty')"
      :description="t('place.list.emptyDescription')"
      :offline="offline"
      @retry="emit('retry')"
    />

    <!-- Results List -->
    <div v-else class="space-y-2">
      <template v-for="(place, index) in places" :key="place.id">
        <SectionHeader
          v-if="sectionBreak?.index === index"
          :title="sectionBreak.title"
          :class="index > 0 && 'pt-3'"
        />
        <PlaceListItem
          :place="place"
          :show-icon="showIcon"
          @mouseenter="emit('place-hover', place.id)"
          @mouseleave="emit('place-leave')"
        />
      </template>
    </div>
  </div>
</template>
