/**
 * An answer from Ask, in Austin: the question in your own words, the search
 * it ran (folded, tap to open), the answer with its places linked, a card for
 * each with why it fits, and follow-ups. Finished, so nothing here calls a
 * model.
 *
 * Assembled from the pieces `AskExchange.vue` draws, in its order and with
 * its classes, rather than the exchange itself: its place cards link to the
 * place's page, a route the embed's router does not have, so here they are
 * told not to navigate.
 *
 * Fixture places: both are known for their outdoor space (the deck over Lake
 * Austin; the garden off South Congress). No hours or ratings are claimed.
 */
import { defineAsyncComponent, h } from 'vue'
import { ITEM_ROW_SURFACES } from '@/components/ui/item-row'
import type { AskExchange } from '@/types/ask.types'
import type { Place } from '@/types/place.types'
import type { ShowcaseEntry } from '@/embed/showcase-loader'

const AskTrace = defineAsyncComponent(() => import('@/components/ask/AskTrace.vue'))
const AskAnswer = defineAsyncComponent(() => import('@/components/ask/AskAnswer.vue'))
const AskFollowUps = defineAsyncComponent(() => import('@/components/ask/AskFollowUps.vue'))
const PlaceCard = defineAsyncComponent(() => import('@/components/place/card').then((m) => m.PlaceCard))

const OSM = 'osm'
const at = <T>(value: T) => ({ value, sourceId: OSM })

function cafe(id: number, name: string, street: string, neighborhood: string, lat: number, lng: number): Place {
  return {
    id: `osm:node:${id}`,
    externalIds: { osm: `node/${id}` },
    name: at(name),
    description: null,
    placeType: at('cafe'),
    geometry: at({ type: 'point', center: { lat, lng } }),
    photos: [],
    address: at({ street1: street, neighborhood, locality: 'Austin', region: 'TX' }),
    contactInfo: { phone: null, email: null, website: null, socials: {} },
    openingHours: null,
    amenities: {},
    summary: null,
    icon: { category: 'food_and_drink', icon: 'cafe', iconPack: 'maki', presetId: 'amenity/cafe' },
    timezone: 'America/Chicago',
    sources: [{ id: OSM, name: 'OpenStreetMap' }],
    lastUpdated: '2026-11-01T00:00:00Z',
    createdAt: '2026-11-01T00:00:00Z',
  }
}

const mozarts = cafe(9_200_000_001, "Mozart's Coffee Roasters", '3825 Lake Austin Blvd', 'Tarrytown', 30.2955, -97.7846)
const cosmic = cafe(9_200_000_002, 'Cosmic Coffee + Beer Garden', '121 Pickle Rd', 'South Austin', 30.2369, -97.7577)

function exchange(): AskExchange {
  const finishedAt = Date.now() - 60_000
  return {
    question: 'quiet cafe with outdoor seating open now',
    steps: [
      { id: 's1', tool: 'find_places', label: 'Searched for cafes', detail: 'cafe, outdoor seating', status: 'done', found: 14 },
      { id: 's2', tool: 'get_place', label: 'Read the places', status: 'done', found: 2 },
    ],
    text: "Two with room outside. Try Mozart's Coffee Roasters for a deck over Lake Austin, or Cosmic Coffee + Beer Garden for a garden out back.",
    places: [
      { place: mozarts, reason: 'Tiered decks right on the water.' },
      { place: cosmic, reason: 'Picnic tables under the trees, away from the street.' },
    ],
    followUps: ['Which is closer to me?', 'Any with Wi-Fi?'],
    startedAt: finishedAt - 6_000,
    finishedAt,
    status: 'done',
  }
}

export default {
  render: () => {
    const ex = exchange()
    return () =>
      h('section', { class: 'flex flex-col gap-3 p-4' }, [
        h('h2', { class: 'text-lg font-bold text-foreground tracking-tight leading-tight' }, ex.question),
        h(AskTrace, { steps: ex.steps, running: false, startedAt: ex.startedAt, finishedAt: ex.finishedAt }),
        h(AskAnswer, { text: ex.text, places: ex.places }),
        h(
          'ol',
          { class: 'flex flex-col gap-2' },
          ex.places.map(({ place, reason }) =>
            h('li', { key: place.id, class: ITEM_ROW_SURFACES.row }, [
              h(PlaceCard, { place: place as Place, variant: 'plain', size: 'sm', density: 'rich', navigate: false }),
              h('p', { class: 'px-3 pb-2.5 text-sm text-foreground' }, reason),
            ]),
          ),
        ),
        h(AskFollowUps, { questions: ex.followUps ?? [] }),
      ])
  },
} satisfies ShowcaseEntry
