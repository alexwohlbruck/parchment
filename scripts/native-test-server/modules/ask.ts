import type { AskAccess, AskEvent } from '../../../server/src/types/ask.types'
import type { Place } from '../../../server/src/types/place.types'
import { get, post, type Route } from '../router'
import { AMELIES, DISCOVERY_PLACE, OPTIMIST_HALL } from '../fixtures/locations'
import { recordedPlace } from '../fixtures/places'

export const askAccess = (): AskAccess => ({
  allowed: true,
  keySource: 'system',
  quota: { used: 6, limit: 100, remaining: 94, resetsAt: new Date(Date.now() + 19 * 86_400_000).toISOString() },
})

/** One answer for any question: a plan for a morning out, with steps that stream in like the real thing. */
export function askEvents(question: string): AskEvent[] {
  const cite = (id: string, reason: string) => ({ place: recordedPlace(id) as Place, reason })
  return [
    { type: 'step', id: 's1', tool: 'find_places', label: 'Searching nearby', detail: question.slice(0, 60), status: 'running' },
    { type: 'step', id: 's1', tool: 'find_places', label: 'Searched nearby', detail: question.slice(0, 60), status: 'done', found: 14 },
    { type: 'step', id: 's2', tool: 'get_place', label: 'Read the places', status: 'done', found: 3 },
    {
      type: 'answer',
      text: 'Start with a croissant at Amelie’s in NoDa, then ride the streetcar uptown to Discovery Place Science, which opens at 10. Finish with lunch at Optimist Hall, a food hall in an old mill a short ride away.',
      places: [
        cite(AMELIES, 'Open all day, with pastries and room to sit.'),
        cite(DISCOVERY_PLACE, 'Hands-on science exhibits and an aquarium, open until 4.'),
        cite(OPTIMIST_HALL, 'A dozen counters under one roof, so everyone picks their own lunch.'),
      ],
      followUps: ['How do I get there by train?', 'Anything open late tonight?'],
    },
    { type: 'done' },
  ]
}

function stream(events: AskEvent[]): Response {
  const encoder = new TextEncoder()
  const body = new ReadableStream<Uint8Array>({
    async start(controller) {
      for (const event of events) {
        controller.enqueue(encoder.encode(`event: ${event.type}\ndata: ${JSON.stringify(event)}\n\n`))
        await Bun.sleep(250)
      }
      controller.close()
    },
  })
  return new Response(body, { headers: { 'content-type': 'text/event-stream', 'cache-control': 'no-cache' } })
}

export const routes: Route[] = [
  get('/ask/access', askAccess),
  post('/ask', ({ body }) => stream(askEvents(String(body?.question ?? '')))),
]
