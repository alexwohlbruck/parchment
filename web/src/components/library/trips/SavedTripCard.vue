<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  ArchiveIcon,
  ArchiveRestoreIcon,
  MoreHorizontalIcon,
  PencilIcon,
  Share2Icon,
  Trash2Icon,
} from 'lucide-vue-next'
import { ItemIcon } from '@/components/ui/item-icon'
import { ItemRow } from '@/components/ui/item-row'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import TripLegChips from '@/components/directions/TripLegChips.vue'
import { formatTimeRange } from '@/lib/directions/trip-display'
import { AppRoute } from '@/router/app-route'
import { useAppService } from '@/services/app.service'
import { useSavedTripsService } from '@/services/library/saved-trips.service'
import { useTripShare } from '@/composables/directions/useTripShare'
import type { SavedTrip } from '@/types/saved-trip.types'

const props = defineProps<{ trip: SavedTrip }>()

const { t } = useI18n()
const appService = useAppService()
const savedTripsService = useSavedTripsService()

const name = computed(() => savedTripsService.displayName(props.trip))
const body = computed(() => props.trip.body)

const tripShare = useTripShare(() =>
  body.value ? { request: body.value.request, trip: body.value.trip, title: name.value } : undefined,
)

const when = computed(() => {
  const trip = body.value?.trip
  if (!trip) return t('library.trips.unreadable')
  const start = new Date(trip.startTime)
  const day = start.toLocaleDateString([], { weekday: 'short', month: 'short', day: 'numeric' })
  return `${day} · ${formatTimeRange(start, new Date(trip.endTime))}`
})

const to = computed(() =>
  body.value
    ? {
        name: AppRoute.TRIP,
        params: { id: body.value.trip.id },
        query: { ...body.value.request, st: props.trip.id },
      }
    : null,
)

async function rename() {
  const next = await appService.prompt({
    title: t('library.trips.rename'),
    defaultValue: name.value,
    continueText: t('general.save'),
  })
  if (next?.trim()) await savedTripsService.renameTrip(props.trip.id, next.trim())
}

</script>

<template>
  <ItemRow :title="name" size="md" :to="to" has-details multiline>
    <template #icon="{ size }">
      <ItemIcon icon="Route" color="cobalt" :size="size" />
    </template>

    <template #details="{ detailClass }">
      <div class="text-muted-foreground truncate tabular-nums" :class="detailClass">{{ when }}</div>
      <TripLegChips v-if="body" :segments="body.trip.segments" class="mt-1" />
    </template>

    <template #trailing>
      <DropdownMenu @update:open="open => open && tripShare.prepare()">
        <DropdownMenuTrigger as-child @click.stop.prevent>
          <Button variant="ghost" size="icon" class="shrink-0" :aria-label="t('general.more')">
            <MoreHorizontalIcon class="size-4" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end" @click.stop>
          <DropdownMenuItem @click="rename">
            <PencilIcon class="size-4" /> {{ t('library.trips.rename') }}
          </DropdownMenuItem>
          <DropdownMenuItem v-if="body" @click="tripShare.shareTrip">
            <Share2Icon class="size-4" /> {{ t('general.share') }}
          </DropdownMenuItem>
          <DropdownMenuItem @click="savedTripsService.setArchived(trip.id, !trip.archivedAt)">
            <component :is="trip.archivedAt ? ArchiveRestoreIcon : ArchiveIcon" class="size-4" />
            {{ t(trip.archivedAt ? 'general.unarchive' : 'general.archive') }}
          </DropdownMenuItem>
          <DropdownMenuSeparator />
          <DropdownMenuItem class="text-destructive" @click="savedTripsService.confirmAndDeleteTrip(trip.id)">
            <Trash2Icon class="size-4" /> {{ t('general.delete') }}
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
    </template>
  </ItemRow>
</template>
