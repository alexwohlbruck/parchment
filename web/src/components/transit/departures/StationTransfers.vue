<script setup lang="ts">
/**
 * Lines a rider reaches from this station without leaving the paid area.
 *
 * Its own section, below the departures, because it answers a different
 * question from the board above it. These trains do not depart from here —
 * the J and Z at Brooklyn Bridge–City Hall are one connection away at
 * Chambers St — so they carry no times, and no "isn't running" state: what
 * this section asserts is that the transfer exists, which is all the
 * agency's transfers.txt tells us.
 *
 * Membership comes from Barrelman, which marks each line `station` or
 * `transfer`. A free transfer bought by a fare rule rather than a walk
 * between platforms is not published there, so it is not claimed here.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import RouteHeading from '@/components/transit/departures/RouteHeading.vue'
import DepartureTimes from '@/components/transit/departures/DepartureTimes.vue'
import type { StationLine } from '@/lib/transit/station-lines'
import type { Dayjs } from 'dayjs'
import { ChevronRightIcon } from 'lucide-vue-next'
import { useOpenDeparture } from '@/composables/transit/useOpenDeparture'
import type { TransferStationTarget } from '@/composables/transit/useStopBoard'
import { formatCountdown, type BoardDeparture, type RouteGroup } from '@/lib/transit/transit-departures'

const props = defineProps<{
  lines: StationLine[]
  /** The station's coordinates — portolan's bullets are resolved against the
   *  pyramid covering this point, so a Brooklyn 4 is not a Long Island one. */
  lat?: number
  lng?: number
  /** Absent when the board never named its feed; a bullet is then inert. */
  feedId?: string
  /** The connecting stations, each with its name and its own grouped board.
   *  A connection is a place: "the R in 6 minutes" only helps once you know it
   *  leaves from Court St, and the name is also what you tap to go there. */
  stations?: Array<TransferStationTarget & { groups: RouteGroup[] }>
  /** Clock the countdowns are measured against. */
  now?: Date | Dayjs
}>()

const emit = defineEmits<{
  (e: 'open', line: StationLine): void
  (e: 'openRoute', routeId: string): void
  (e: 'openStation', station: TransferStationTarget): void
}>()

const { t } = useI18n()
const openDeparture = useOpenDeparture()

/**
 * Two lists, because they are two different promises.
 *
 * A `transfer` is published in the agency's own transfers.txt: the operator
 * asserts the connection and it is normally made inside the paid area. A
 * `nearby` line is one no feed connects to this station, found by walking
 * distance alone — at Rector St the 1 is fifty metres away and reaching it
 * means leaving through the turnstiles and paying again. Drawn as one list
 * they read as one promise, and the second one would be a lie.
 *
 * The distance is shown rather than described, which is the honest signal: a
 * row that says "50 m" is plainly somewhere you walk to.
 */
/** Transfer lines still needing a bullet row: the ones no board covers. When
 *  a connection has departures, its times say everything the bullet did. */
const uncoveredTransfers = computed(() => {
  const withTimes = new Set(
    (props.stations ?? []).flatMap((st) => st.groups.map((g) => g.route.id)),
  )
  return props.lines.filter((l) => l.via === 'transfer' && !withTimes.has(l.id))
})

/** Walk-to lines. Never timed: the board that would answer when they leave is
 *  the other stop's, and no feed connects it to this one. */
const nearbyLines = computed(() => props.lines.filter((l) => l.via === 'nearby'))

const hasTransfers = computed(
  () => (props.stations?.length ?? 0) > 0 || uncoveredTransfers.value.length > 0,
)

const countdown = (dep: BoardDeparture) => (props.now ? formatCountdown(dep, props.now) : '')

/** A station is only a link when we know where it is. */
function openStation(station: TransferStationTarget) {
  if (!station.osm && (station.lat == null || station.lng == null)) return
  emit('openStation', station)
}
</script>

<template>
  <section
    v-if="hasTransfers || nearbyLines.length"
    class="mt-3 pt-3 border-t space-y-4"
  >
    <!-- Transfers: a connecting station's own board, so these carry times -->
    <div v-if="hasTransfers">
      <h3 class="text-sm font-medium mb-2">{{ t('place.transit.transfers') }}</h3>

      <div class="space-y-4">
        <!-- One block per connecting station: its name, then what leaves it -->
        <div v-for="station in stations ?? []" :key="station.name">
          <component
            :is="station.osm || (station.lat != null && station.lng != null) ? 'button' : 'div'"
            class="flex items-center gap-1 mb-1.5 text-left group/station"
            :class="(station.osm || station.lat != null) && 'cursor-pointer'"
            @click="openStation(station)"
          >
            <span
              class="text-xs font-medium text-muted-foreground group-hover/station:text-foreground transition-colors"
            >
              {{ station.name }}
            </span>
            <ChevronRightIcon
              v-if="station.osm || (station.lat != null && station.lng != null)"
              class="h-3 w-3 text-muted-foreground/60 group-hover/station:text-foreground transition-colors"
            />
          </component>

          <div class="space-y-3">
            <div v-for="group in station.groups" :key="group.routeKey">
              <RouteHeading
                :route="group.route"
                :lat="lat"
                :lng="lng"
                class="mb-1.5"
                @click="emit('openRoute', group.route.id)"
              />

              <div class="space-y-1.5 ml-1">
                <div
                  v-for="dir in group.directions"
                  :key="dir.headsign"
                  class="flex items-center justify-between gap-3"
                >
                  <button
                    type="button"
                    class="text-sm truncate min-w-0 text-left"
                    @click="dir.departures[0] && openDeparture(feedId, dir.departures[0])"
                  >{{ dir.headsign }}</button>
                  <DepartureTimes
                    :departures="dir.departures"
                    :format="countdown"
                    :feed-id="feedId"
                    class="gap-0.5 shrink-0"
                  />
                </div>
              </div>
            </div>
          </div>
        </div>

        <!-- A transfer no board covered: still worth saying it exists. -->
        <ul v-if="uncoveredTransfers.length" class="space-y-1.5">
          <li v-for="line in uncoveredTransfers" :key="line.id">
            <RouteHeading
              :route="line"
              :lat="lat"
              :lng="lng"
              :interactive="!!feedId"
              class="w-full"
              @click="feedId && emit('open', line)"
            />
          </li>
        </ul>
      </div>
    </div>

    <!-- Nearby: a walk to another operator's stop, so distance, not times -->
    <div v-if="nearbyLines.length">
      <h3 class="text-sm font-medium mb-2">{{ t('place.transit.nearby') }}</h3>

      <ul class="space-y-1.5">
        <li v-for="line in nearbyLines" :key="line.id">
          <RouteHeading
            :route="line"
            :lat="lat"
            :lng="lng"
            :interactive="!!feedId"
            class="w-full"
            @click="feedId && emit('open', line)"
          >
            <span
              v-if="line.distanceM != null"
              class="text-xs text-muted-foreground/70 shrink-0 ml-auto tabular-nums"
            >
              {{ line.distanceM }} m
            </span>
          </RouteHeading>
        </li>
      </ul>
    </div>
  </section>
</template>
