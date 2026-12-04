import { computed, type Ref } from 'vue'
import {
  ownStationLines,
  transferLinesOf,
  type StationLine,
  type StationLinesContext,
  type StationRoute,
} from '@/lib/transit/station-lines'
import { useStationLinesStore } from '@/stores/transit/station-lines.store'

const EMPTY_CTX: StationLinesContext = { known: false }

export function setPlaceTransitLines(
  placeId: string | undefined,
  routes: StationRoute[] | undefined,
  ctx?: { feedId?: string; runningRouteIds?: Iterable<string>; serviceKnown?: boolean },
) {
  useStationLinesStore().setLines(placeId, routes, ctx)
}

/**
 * The lines this station runs.
 *
 * Only its own: a line reachable by transfer does not depart from here, and
 * putting it in this row made the header lie twice over. The row dims a bullet
 * whose line has no run on the board — which is honest for a line that stops
 * here and simply isn't running — but a transfer line has no run on this
 * board by construction, so every one of them rendered as "isn't running now"
 * while the trains were in fact turning up one platform away.
 */
export function usePlaceTransitLines(placeId: Ref<string | undefined>) {
  const { byPlace } = useStationLinesStore()
  return computed<StationLine[]>(() => {
    const entry = placeId.value ? byPlace[placeId.value] : undefined
    return entry ? ownStationLines(entry) : []
  })
}

/**
 * The lines a rider reaches from here without boarding one that calls here —
 * the J and Z at Chambers St from Brooklyn Bridge–City Hall, and the bus from
 * the stop outside the door.
 *
 * The two arrive by different routes and the difference is real: a `transfer`
 * is published in the agency's own `transfers.txt`, so it is a connection the
 * operator asserts and usually one made inside the paid area; a `nearby` line
 * is one nothing in either feed joins to this station, found by walking
 * distance alone, and may well cost another fare. Published connections lead,
 * then the neighbours by how far away they are.
 *
 * Never marked out of service. The board that would answer that question is
 * the other stop's, not this one's, so the honest answer here is to say the
 * connection exists and stop there.
 */
export function usePlaceTransferLines(placeId: Ref<string | undefined>) {
  const { byPlace } = useStationLinesStore()
  return computed<StationLine[]>(() => {
    const entry = placeId.value ? byPlace[placeId.value] : undefined
    return entry ? transferLinesOf(entry.routes) : []
  })
}

/** The board's own context — feed and window — for the same place. */
export function usePlaceTransitLinesContext(placeId: Ref<string | undefined>) {
  const { byPlace } = useStationLinesStore()
  return computed<StationLinesContext>(
    () => (placeId.value && byPlace[placeId.value]?.ctx) || EMPTY_CTX,
  )
}
