<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { BookmarkIcon, SearchIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { EmptyState } from '@/components/ui/empty-state'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import SavedTripCard from '@/components/library/trips/SavedTripCard.vue'
import { useConnectivity } from '@/composables/useConnectivity'
import { AppRoute } from '@/router/app-route'
import { useSavedTripsService } from '@/services/library/saved-trips.service'
import { useSavedTripsStore } from '@/stores/library/saved-trips.store'

const { t } = useI18n()
const savedTripsService = useSavedTripsService()
const { trips } = storeToRefs(useSavedTripsStore())
const { isOffline, onReconnected } = useConnectivity()

const loading = ref(trips.value.length === 0)
const searchQuery = ref('')

async function load() {
  await savedTripsService.fetchTrips()
  loading.value = false
}

onMounted(load)
onReconnected(load)

const active = computed(() => trips.value.filter(trip => !trip.archivedAt))

const filtered = computed(() => {
  const q = searchQuery.value.trim().toLowerCase()
  if (!q) return active.value
  return active.value.filter(trip => (trip.name ?? '').toLowerCase().includes(q))
})
</script>

<template>
  <div v-if="loading" class="flex-1 flex items-center justify-center py-12">
    <Spinner />
  </div>

  <div v-else-if="!active.length" class="min-h-full flex items-start justify-center p-4">
    <EmptyState
      :icon="BookmarkIcon"
      :title="t('library.trips.empty.title')"
      :description="t('library.trips.empty.description')"
      :offline="isOffline"
      offline-actions
      class="mt-20"
      @retry="load"
    >
      <Button size="sm" variant="outline" as-child>
        <RouterLink :to="{ name: AppRoute.DIRECTIONS }">{{ t('directions.planRoute') }}</RouterLink>
      </Button>
    </EmptyState>
  </div>

  <div v-else class="min-h-full flex flex-col gap-2">
    <div class="relative">
      <SearchIcon class="absolute left-2.5 top-3 size-4 text-muted-foreground" />
      <Input v-model="searchQuery" class="w-full pl-8" :placeholder="t('library.search.trips')" />
    </div>

    <div v-if="filtered.length" class="flex flex-col gap-2 pb-4">
      <SavedTripCard v-for="trip in filtered" :key="trip.id" :trip="trip" class="w-full" />
    </div>
    <EmptyState
      v-else
      :icon="SearchIcon"
      :title="t('library.empty.searchResults', { entityPlural: t('library.entities.trips.title.plural') })"
      class="mt-12"
    >
      <Button size="sm" variant="outline" @click="searchQuery = ''">
        {{ t('general.clearSearch') }}
      </Button>
    </EmptyState>
  </div>
</template>
