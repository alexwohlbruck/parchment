import {
  ASK_OPTION,
  FULL_SEARCH_OPTION,
  BROWSE_OPTION_PREFIX,
  RECENT_ASK_PREFIX,
  buildSearchSuggestions,
} from '@/services/search/search-suggestions.service'
import { recentSearchRoute } from '@/services/place/place-display'
import { Command } from '@/types/command.types'
import { getPlaceRoute, getTransitStopRoute } from '@/lib/place/place-route'
import {
  ensureStopIndexAt,
  osmForStop,
} from '@/services/transit/portolan/portolan-stops.service'
import { SearchIcon } from 'lucide-vue-next'

import { useCommandService } from '@/services/command/command.service'
import { useCategoryStore } from '@/stores/place/category.store'
import { COMMON_CATEGORIES } from '@/lib/place/common-categories'
import {
  createBrandResultsRoute,
  createSearchResultsRoute,
} from '@/lib/search/search-result'

import { AppRoute } from '@/router/app-route'
import { CommandName } from '@/lib/command/command-name'
import type { CommandContext } from './command-context'

export function searchCommands(context: CommandContext): Command[] {
  const { router, t } = context

  return [
    {
      id: CommandName.SEARCH,
      name: t('palette.commands.search.name'),
      description: t('palette.commands.search.description'),
      hotkey: ['/'],
      icon: SearchIcon,
      keywords: t('palette.commands.search.keywords'),
      action: async (itemId: string) => {
        // Re-running a recent search — navigate; Search.vue records the
        // committed query (single choke-point for all text searches).
        if (typeof itemId === 'string' && itemId.startsWith('recent-search:')) {
          const q = itemId.slice('recent-search:'.length)
          router.push({
            name: AppRoute.SEARCH_RESULTS,
            query: { q },
          })
          return
        }

        if (itemId.startsWith(RECENT_ASK_PREFIX)) {
          const { q, thread } = JSON.parse(
            decodeURIComponent(itemId.slice(RECENT_ASK_PREFIX.length)),
          )
          router.push(
            recentSearchRoute({
              kind: 'ask',
              query: q,
              threadId: thread,
              at: 0,
            }),
          )
          return
        }

        if (itemId === ASK_OPTION) {
          const { currentSearchQuery } = useCommandService()
          router.push({
            name: AppRoute.ASK,
            query: { q: currentSearchQuery.value },
          })
          return
        }

        if (itemId.startsWith(BROWSE_OPTION_PREFIX)) {
          await router.push(
            createSearchResultsRoute(
              JSON.parse(
                decodeURIComponent(itemId.slice(BROWSE_OPTION_PREFIX.length)),
              ),
            ),
          )
          return
        }

        if (itemId === FULL_SEARCH_OPTION) {
          const { currentSearchQuery } = useCommandService()
          router.push({
            name: AppRoute.SEARCH_RESULTS,
            query: { q: currentSearchQuery.value },
          })
          return
        }

        if (itemId.startsWith('category:')) {
          const categoryId = itemId.replace('category:', '')
          const categoryStore = useCategoryStore()

          // Look up for optional enrichment (name, icon color), but navigate
          // regardless — categoryId alone is enough for Search.vue to work.
          // The curated list is the second source because the registry is
          // capped at 1000 presets and most everyday categories fall past it;
          // without this a shortcut lands on a title derived from its preset
          // id ("Wlan" for internet_access/wlan).
          const category = categoryStore.getCategoryById(categoryId)
          const common = COMMON_CATEGORIES.find(c => c.id === categoryId)
          const name =
            category?.name ?? (common ? t(common.labelKey) : undefined)
          const iconCategory = category?.iconCategory ?? common?.category
          await router.push(
            createSearchResultsRoute({
              categoryId,
              categoryName: name,
              categoryIconCategory: iconCategory,
            }),
          )
        } else if (itemId.startsWith('brand:')) {
          // Payload carries the brand key + original-cased name (needed to
          // browse name-only brands, whose OSM tag value is case-sensitive).
          const payload = JSON.parse(
            decodeURIComponent(itemId.slice('brand:'.length)),
          )
          await router.push(createBrandResultsRoute(payload.key, payload.name))
        } else if (itemId.startsWith('transit-stop:')) {
          // A GTFS-only stop. Barrelman already skipped stops portolan
          // matched to OSM, but the client-side index is re-checked here —
          // it may be fresher than the server's — before falling back to a
          // name+coords place view with the transit widget expanded.
          const payload = JSON.parse(
            decodeURIComponent(itemId.slice('transit-stop:'.length)),
          )
          await ensureStopIndexAt(payload.lat, payload.lng)
          const osm = osmForStop(
            payload.feedOnestopId,
            payload.stopId,
            payload.lat,
            payload.lng,
          )
          if (osm) {
            const [type, id] = osm.split('/')
            router.push({
              name: AppRoute.PLACE,
              params: { type, id },
              query: { complex: '1' },
            })
          } else {
            router.push(
              getTransitStopRoute(payload.name, payload.lat, payload.lng),
            )
          }
        } else {
          // Regular place navigation (transit-route/ ids resolve to the
          // transit route detail view inside getPlaceRoute).
          const route = getPlaceRoute(itemId)
          router.push(route)
        }
      },
      arguments: [
        {
          id: 'places',
          name: t('palette.commands.search.arguments.places.name'),
          type: 'string',
          getItems: buildSearchSuggestions,
        },
      ],
    },
  ]
}
