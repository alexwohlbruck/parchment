import { computed, toValue, watch, type MaybeRefOrGetter } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { AppRoute } from '@/router/app-route'
import { getStationRoute } from '@/lib/place/place-route'
import { groupDepartures } from '@/lib/transit/transit-departures'
import { ensureBulletsAt } from '@/services/transit/portolan/portolan-bullets.service'
import { ensureStopIndexAt, osmForStop } from '@/services/transit/portolan/portolan-stops.service'
import { useTransitClock } from '@/composables/transit/useTransitClock'
import type { TransitDeparture, TransitStopInfo } from '@/types/place.types'

export interface TransferStationTarget {
  name: string
  lat?: number
  lng?: number
  osm?: string
}

/** A stop's departures grouped by route, its connecting stations' boards, and the taps that open them. */
export function useStopBoard(
  transitInfo: MaybeRefOrGetter<TransitStopInfo | null | undefined>,
  departures: MaybeRefOrGetter<TransitDeparture[]>,
  { limit }: { limit?: number } = {},
) {
  const { t } = useI18n()
  const router = useRouter()
  const currentTime = useTransitClock()

  const groupOptions = (groupLimit?: number) => ({
    unknownDirectionLabel: t('place.transit.unknownDirection'),
    limit: groupLimit,
    dayLabels: {
      tonight: t('place.transit.tonight'),
      tomorrow: t('place.transit.tomorrow'),
    },
  })

  watch(
    () => [toValue(transitInfo)?.lat, toValue(transitInfo)?.lng],
    ([lat, lng]) => {
      void ensureBulletsAt(lat, lng)
      void ensureStopIndexAt(lat, lng)
    },
    { immediate: true },
  )

  const routeGroups = computed(() => groupDepartures(toValue(departures), currentTime.value, groupOptions(limit)))

  /** Kept per station: these runs leave another platform, so merging them into the board would say they leave here. */
  const transferStations = computed(() =>
    (toValue(transitInfo)?.transferStations || [])
      .map(station => ({
        name: station.name,
        lat: station.lat,
        lng: station.lng,
        osm: osmForStop(station.feedOnestopId, station.stopId, station.lat, station.lng) ?? undefined,
        groups: groupDepartures(station.departures, currentTime.value, groupOptions(2)),
      }))
      .filter(station => station.groups.length),
  )

  /** Portolan's OSM object when it has one: three stations called "Chambers St" are told apart only by it. */
  function openTransferStation(station: TransferStationTarget) {
    const to = getStationRoute(station)
    if (to) router.push(to)
  }

  function openRoute(routeId?: string) {
    const feedId = toValue(transitInfo)?.feedId
    if (!feedId || !routeId) return
    router.push({ name: AppRoute.TRANSIT_ROUTE, params: { feedId, routeId } })
  }

  return { currentTime, routeGroups, transferStations, openTransferStation, openRoute }
}
