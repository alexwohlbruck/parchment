<script setup lang="ts">
import type { Place } from '@/types/place.types'
import { PlaceCard } from '@/components/place/card'

/** A place row in a list of results, showing everything the record carries. */
withDefaults(
  defineProps<{
    place: Place
    showIcon?: boolean
  }>(),
  { showIcon: true },
)
</script>

<template>
  <PlaceCard :place="place" variant="row" size="sm" density="rich" :show-icon="showIcon" />
</template>
