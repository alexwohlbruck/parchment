/**
 * A live departure board for the MBTA Red Line at Downtown Crossing,
 * southbound toward Ashmont/Braintree; choosing a run plans around it.
 */
import { defineAsyncComponent, h, ref } from 'vue'
import type { BoardCard } from '@/components/transit/departures/DepartureBoard.vue'
import type { ShowcaseEntry } from '@/embed/showcase-loader'

const DepartureBoard = defineAsyncComponent(
  () => import('@/components/transit/departures/DepartureBoard.vue'),
)

const RED_LINE = { name: 'RL', color: 'DA291C', textColor: 'FFFFFF' }

/** Departures a few minutes apart, from now, as the Red Line's trunk runs. */
function departures(): BoardCard[] {
  const now = Date.now()
  const at = (min: number) => new Date(now + min * 60_000)
  const clock = (d: Date) => d.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' })
  const route = { shortName: RED_LINE.name, color: RED_LINE.color, textColor: RED_LINE.textColor }
  return [
    { ms: at(1).getTime(), route, card: { lead: '1 min', sub: clock(at(1)), run: true, live: true, clickable: true } },
    { ms: at(5).getTime(), route, card: { lead: '5 min', sub: clock(at(5)), planned: true, live: true, clickable: true } },
    { ms: at(11).getTime(), route, card: { lead: '11 min', sub: clock(at(11)), live: true, clickable: true, delaySec: 120, scheduledSub: clock(at(9)) } },
    { ms: at(16).getTime(), route, card: { lead: '16 min', sub: clock(at(16)), clickable: true } },
  ]
}

export default {
  render: () => {
    const cards = ref(departures())
    return () =>
      h(DepartureBoard, {
        cards: cards.value,
        lineName: RED_LINE.name,
        lineColor: RED_LINE.color,
        lineTextColor: RED_LINE.textColor,
        onChoose: (ms: number) => {
          cards.value = cards.value.map((c) => ({ ...c, card: { ...c.card, planned: c.ms === ms } }))
        },
      })
  },
} satisfies ShowcaseEntry
