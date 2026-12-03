/**
 * A day in Philadelphia, as Timeline lists it from a connected location
 * history: the month's daily distance, today's totals, then where you stopped
 * and how you moved between, by bike, train and on foot.
 */
import { defineAsyncComponent, h } from 'vue'
import dayjs from 'dayjs'
import { useI18n } from 'vue-i18n'
import { StatTile } from '@/components/ui/stat'
import { useAppStore } from '@/stores/app.store'
import { useUnits } from '@/composables/useUnits'
import { UnitSystem } from '@/types/map.types'
import { formatDurationCompact } from '@/lib/time-format'
import { distancePrecision, summarizeEntries } from '@/lib/timeline/timeline-days'
import { TravelMode } from '@server/types/unified-routing.types'
import type {
  LocationHistoryDailyStats,
  LocationHistoryEntry,
  LocationHistorySegment,
  LocationHistoryStop,
} from '@server/types/location-history.types'
import type { ShowcaseEntry } from '@/embed/showcase-loader'

const TimelineStopRow = defineAsyncComponent(() => import('@/components/timeline/TimelineStopRow.vue'))
const TimelineSegmentRow = defineAsyncComponent(() => import('@/components/timeline/TimelineSegmentRow.vue'))
const DailyDistanceChart = defineAsyncComponent(() => import('@/components/timeline/DailyDistanceChart.vue'))

const today = dayjs().startOf('day')
const at = (hhmm: string) => {
  const [h, m] = hhmm.split(':').map(Number)
  return today.hour(h!).minute(m!)
}

function stop(id: string, name: string, from: string, to: string, lat: number, lng: number): LocationHistoryStop {
  const start = at(from)
  const end = at(to)
  return {
    type: 'stop',
    id,
    name,
    address: null,
    coordinate: { lat, lng },
    startTime: start.toISOString(),
    endTime: end.toISOString(),
    duration: end.diff(start, 'second'),
  }
}

function segment(id: string, mode: TravelMode, from: string, to: string, meters: number): LocationHistorySegment {
  const start = at(from)
  const end = at(to)
  return {
    type: 'segment',
    id,
    mode,
    startTime: start.toISOString(),
    endTime: end.toISOString(),
    duration: end.diff(start, 'second'),
    distance: meters,
    geometry: [],
  }
}

const entries: LocationHistoryEntry[] = [
  stop('rittenhouse', 'Rittenhouse Square', '8:05', '8:40', 39.9496, -75.1718),
  segment('ride', TravelMode.CYCLING, '8:40', '8:52', 2900),
  stop('art-museum', 'Philadelphia Museum of Art', '8:52', '11:30', 39.9656, -75.1810),
  segment('train', TravelMode.TRANSIT, '11:34', '11:48', 2600),
  stop('reading-terminal', 'Reading Terminal Market', '11:48', '12:35', 39.9533, -75.1590),
  segment('walk', TravelMode.WALKING, '12:35', '12:50', 1100),
  stop('independence-hall', 'Independence Hall', '12:50', '13:40', 39.9489, -75.1500),
]

/** Thirty days of distance, steady, with the odd long day; today is the last bar. */
const dailyStats: LocationHistoryDailyStats[] = Array.from({ length: 30 }, (_, i) => {
  const date = today.subtract(29 - i, 'day')
  const weekend = date.day() === 0 || date.day() === 6
  const meters = i === 29 ? 6600 : (weekend ? 9000 : 4200) + ((i * 2654) % 5200)
  return { date: date.format('YYYY-MM-DD'), distance: meters, duration: Math.round(meters / 2) }
})

export default {
  render: () => {
    useAppStore().unitSystem = UnitSystem.IMPERIAL
    const { t } = useI18n()
    const { formatDistance } = useUnits()
    const summary = summarizeEntries(entries)
    const day = today.format('YYYY-MM-DD')

    return () =>
      h('div', { class: 'flex flex-col p-3' }, [
        h(DailyDistanceChart, { class: '-mx-3', stats: dailyStats, rangeStart: day, rangeEnd: day }),
        h('div', { class: 'grid grid-cols-3 gap-2 mt-2' }, [
          h(StatTile, { label: t('timeline.stats.places'), value: summary.places }),
          h(StatTile, {
            label: t('timeline.stats.distance'),
            value: formatDistance(summary.distance, { precision: distancePrecision(summary.distance) }),
          }),
          h(StatTile, { label: t('timeline.stats.moving'), value: formatDurationCompact(summary.moving) }),
        ]),
        h('ol', { class: 'relative mt-3' }, [
          h('span', { class: 'absolute left-[9.5px] top-4 bottom-4 w-px bg-border', 'aria-hidden': 'true' }),
          ...entries.map((entry) =>
            entry.type === 'stop'
              ? h(TimelineStopRow, { key: entry.id, stop: entry, day })
              : h(TimelineSegmentRow, { key: entry.id, segment: entry, day }),
          ),
        ]),
      ])
  },
} satisfies ShowcaseEntry
