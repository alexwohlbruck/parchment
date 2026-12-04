import { reactive } from 'vue'
import { defineStore } from 'pinia'
import type { StationLinesEntry, StationRoute } from '@/lib/transit/station-lines'

/**
 * Bridge between the transit departures widget and the place header.
 *
 * The line bullets for a station (N Q R W S 1 2 3 7…) belong next to the
 * place title, Apple-Maps style — but the data arrives with the transit
 * widget's async fetch, deep in the widget tree. The widget publishes the
 * lines here per place id; the header subscribes.
 *
 * They come out in portolan's bullet order, because the map is usually
 * open beside the panel and the two must agree: Columbus Circle listed
 * 1 2 A B C D here while the map drew A C · B D · 1 2, which is the order
 * the MTA and Apple both use. Sorting on the way OUT rather than the way
 * in means every subscriber gets it, whatever published the lines.
 *
 * Read as two lists, because they answer different questions: the lines the
 * station runs, and the lines a transfer reaches. Only the first belongs
 * beside the title.
 */
export const useStationLinesStore = defineStore('station-lines', () => {
  const byPlace = reactive<Record<string, StationLinesEntry>>({})

  function setLines(
    placeId: string | undefined,
    routes: StationRoute[] | undefined,
    ctx?: { feedId?: string; runningRouteIds?: Iterable<string>; serviceKnown?: boolean },
  ) {
    if (!placeId || !routes?.length) return
    const running = new Set(ctx?.runningRouteIds ?? [])
    byPlace[placeId] = {
      routes,
      running,
      ctx: {
        feedId: ctx?.feedId,
        // Nothing running at all means the board is empty or absent, and an
        // absent board says nothing about the schedule — dimming every
        // bullet on it would be an assertion we cannot make. Unless the
        // caller says otherwise: a station every line is skipping today has
        // an empty running set the board DID vouch for, and every bullet
        // dimmed is exactly the truth.
        known: ctx?.serviceKnown ?? running.size > 0,
      },
    }
  }

  return { byPlace, setLines }
})
