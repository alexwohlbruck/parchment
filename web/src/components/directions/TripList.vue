<script setup lang="ts">
import { useOpenTrip } from '@/composables/directions/useOpenTrip'
import { useTripListAdvice } from '@/composables/directions/useTripAdvice'
import type { TripsResponse } from '@/types/directions.types'
import TripListRow from './TripListRow.vue'
import TripRows from './TripRows.vue'
import CrossoverTip from './CrossoverTip.vue'

const props = defineProps<{ trips: TripsResponse; grouped?: boolean }>()

const { openTrip } = useOpenTrip(() => props.trips.request)
const advice = useTripListAdvice(() => props.trips.trips)
</script>

<template>
  <CrossoverTip v-if="advice.crossover" :tip="advice.crossover" />
  <TripRows :trips="trips.trips" :advice="advice" :grouped="grouped" v-slot="{ trip, status, sectioned }">
    <TripListRow :trip="trip" :status="status" :hide-type="sectioned" @click="openTrip" />
  </TripRows>
</template>
