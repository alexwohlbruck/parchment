/**
 * Searching by need: type "water fountain", or tap an amenity, and the nearest
 * ones come back as the app's own result rows.
 *
 * Where: the host's city when it has one (`near`, see live-plan.ts) — round
 * the landmark its trips go to, every amenity searched up front by the host
 * with the app's own category search; or else around the Ferry Building in
 * San Francisco, from the fixture.
 *
 * What it found goes to the host (`places`) for a map beside it to draw as
 * the app draws search results, and the row the reader points at with it
 * (`place-focus`).
 */
import { computed, defineAsyncComponent, h, ref, shallowRef } from 'vue'
import { SearchIcon } from 'lucide-vue-next'
import { Input } from '@/components/ui/input'
import { ItemIcon } from '@/components/ui/item-icon'
import { getCategoryColor } from '@/services/place/place-colors'
import { useCategoryPaletteStore } from '@/stores/place/category-palette.store'
import { useThemeStore } from '@/stores/theme.store'
import { useUnits } from '@/composables/useUnits'
import { useAppStore } from '@/stores/app.store'
import { UnitSystem } from '@/types/map.types'
import type { ShowcaseEntry } from '@/embed/showcase-loader'
import { AMENITY_SEARCHES, type AmenityPlace, type AmenitySearch } from './fixtures/amenities'
import { sendToHost } from '../host'
import { hostCity, onLiveData, placesFrom } from './live-plan'

/** The Ferry Building, where the fixture searched from: [lng, lat]. */
const FERRY_BUILDING: [number, number] = [-122.3937, 37.7955]

interface Where {
  live: boolean
  city: string
  /** What the results header says they are near. */
  near: string
  center: [number, number]
}

const PlaceTypeChip = defineAsyncComponent(
  () => import('@/components/place/details/PlaceTypeChip.vue'),
)
const PlaceCard = defineAsyncComponent(() =>
  import('@/components/place/card').then((m) => m.PlaceCard),
)

/** The search a query means, by the category's name or what people call it. */
function match(query: string): AmenitySearch | null {
  const q = query.trim().toLowerCase()
  if (q.length < 2) return null
  return (
    AMENITY_SEARCHES.find((s) =>
      [s.category.name, ...s.aliases].some((a) => a.toLowerCase().startsWith(q)),
    ) ??
    AMENITY_SEARCHES.find((s) =>
      [s.category.name, ...s.aliases].some((a) => a.toLowerCase().includes(q)),
    ) ??
    null
  )
}

export default {
  render: () => {
    const themeStore = useThemeStore()
    // San Francisco, so feet. Storage is in memory: this sets nothing beyond this page.
    useAppStore().unitSystem = UnitSystem.IMPERIAL
    const { formatDistance } = useUnits()
    // Public, as the app loads it; the fallback palette covers a failure.
    void useCategoryPaletteStore().loadPalette()

    const query = ref('water fountain')
    const active = shallowRef<AmenitySearch>(match(query.value) ?? AMENITY_SEARCHES[0]!)
    const fixtureWhere: Where = { live: false, city: 'San Francisco', near: 'the Ferry Building, Embarcadero', center: FERRY_BUILDING }
    const urlNear = hostCity()
    /** Where the search is; null while a live one is on its way. */
    const where = shallowRef<Where | null>(urlNear ? null : fixtureWhere)
    /** A live search's results, by preset, as they come. */
    const live = shallowRef(new Map<string, AmenityPlace[]>())

    const color = computed(() => getCategoryColor(active.value.category.iconCategory, themeStore.isDark))
    /** The results shown: the live ones for the reader's city, or the fixture's. */
    const results = computed<AmenityPlace[]>(() =>
      urlNear ? live.value.get(active.value.category.presetId) ?? [] : active.value.results,
    )

    function report() {
      const w = where.value
      if (!w) return
      sendToHost({
        type: 'places',
        places: JSON.parse(JSON.stringify(results.value.map(r => r.place))),
        center: w.center,
        live: w.live,
        city: w.city,
        near: w.near,
      })
    }

    /** Every amenity was searched up front: switching only shows another. */
    function search(_preset: string) {
      report()
    }

    function choose(search: AmenitySearch) {
      active.value = search
      query.value = search.category.name
      void search_(search)
    }
    const search_ = (s: AmenitySearch) => search(s.category.presetId)

    function onQuery(value: string | number) {
      query.value = String(value)
      const found = match(query.value)
      if (found && found !== active.value) {
        active.value = found
        void search_(found)
      }
    }

    if (urlNear) {
      // The host's searches round its city's landmark, every amenity a chip
      // can switch to; until they come, the panel waits, empty.
      onLiveData((plans) => {
        const spot = plans.pair.destination
        live.value = new Map(Object.entries(plans.places).map(([id, found]) => [id, placesFrom(found)]))
        where.value = { live: plans.live, city: plans.city, near: spot.name, center: [spot.lng, spot.lat] }
        report()
      })
    } else {
      queueMicrotask(report)
    }

    const point = (id: string | null) => sendToHost({ type: 'place-focus', id })

    return () =>
      h('div', { class: 'flex flex-col gap-3 p-4' }, [
        // The search box
        h('div', { class: 'relative' }, [
          h(SearchIcon, {
            class: 'pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground',
          }),
          h(Input, {
            modelValue: query.value,
            'onUpdate:modelValue': onQuery,
            placeholder: 'Search for a place or a need',
            'aria-label': 'Search',
            class: 'pl-9',
          }),
        ]),

        // Amenity shortcuts
        h(
          'div',
          { class: 'flex flex-wrap gap-2' },
          AMENITY_SEARCHES.map((s) =>
            // The chip draws no selected state of its own (and takes no
            // attrs). The chosen one keeps full strength with a hairline and
            // a soft halo in its category colour; the rest step back.
            h(
              'span',
              {
                key: s.category.presetId,
                class: 'inline-flex rounded-full transition-[box-shadow,opacity] duration-200',
                style: (() => {
                  if (s.category.presetId !== active.value.category.presetId) return { opacity: 0.6 }
                  const c = getCategoryColor(s.category.iconCategory, themeStore.isDark)
                  return {
                    boxShadow: `0 0 0 1px color-mix(in srgb, ${c} 55%, transparent), 0 0 0 4px color-mix(in srgb, ${c} 14%, transparent)`,
                  }
                })(),
              },
              h(PlaceTypeChip, {
                presetId: s.category.presetId,
                name: s.category.name,
                icon: s.category.icon,
                iconPack: s.category.iconPack,
                iconCategory: s.category.iconCategory,
                onClick: () => choose(s),
              }),
            ),
          ),
        ),

        // The results header, as the search view draws it
        h('div', { class: 'flex items-center gap-3 pt-1' }, [
          h(ItemIcon, {
            icon: active.value.category.icon,
            iconPack: active.value.category.iconPack,
            customColor: color.value,
            variant: 'solid',
            shape: 'circle',
            size: 'md',
          }),
          h('div', { class: 'flex min-w-0 flex-col' }, [
            h('h2', { class: 'text-lg font-bold leading-tight tracking-tight text-foreground' }, active.value.category.name),
            h('span', { class: 'text-sm text-muted-foreground' }, where.value ? `Near ${where.value.near}` : '\u00a0'),
          ]),
        ]),

        // Results; the one pointed at is raised on the map beside it, as in the app.
        h(
          'div',
          { class: 'space-y-2', onMouseleave: () => point(null) },
          results.value.map((r) =>
            h('div', { key: r.place.id, onMouseenter: () => point(r.place.id), onFocusin: () => point(r.place.id) }, [
              h(
                PlaceCard,
                {
                  place: r.place,
                  variant: 'row',
                  size: 'sm',
                  density: 'rich',
                  navigate: false,
                },
                {
                  trailing: () =>
                    h(
                      'span',
                      { class: 'shrink-0 self-start text-xs font-medium tabular-nums text-muted-foreground' },
                      formatDistance(r.meters),
                    ),
                },
              ),
            ]),
          ),
        ),
      ])
  },
} satisfies ShowcaseEntry
