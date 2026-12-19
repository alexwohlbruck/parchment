import { describe, it, expect, beforeEach } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAskStore } from './ask.store'
import type { PlaceDraft } from '@/types/place.types'

describe('ask store', () => {
  beforeEach(() => setActivePinia(createPinia()))

  it('builds the current exchange from the stream, trip included', () => {
    const store = useAskStore()
    store.start('how do I get home on citibike', { followUp: false })
    store.apply({ type: 'step', id: 's1', tool: 'plan_trip', label: 'Planning the trip', status: 'running' })
    store.apply({ type: 'step', id: 's1', tool: 'plan_trip', label: 'Planning the trip', status: 'done' })
    store.apply({
      type: 'trip',
      from: { lat: 40.666, lng: -73.96 },
      to: { name: 'Home', lat: 40.672, lng: -73.953 },
      kind: 'bikeshare',
    })
    store.apply({ type: 'answer', text: 'Grab a bike at Carroll St.', places: [] })
    store.apply({ type: 'done' })

    expect(store.current).toMatchObject({
      status: 'done',
      steps: [{ id: 's1', status: 'done' }],
      trip: { to: { name: 'Home' }, kind: 'bikeshare' },
      text: 'Grab a bike at Carroll St.',
    })
  })

  it('replays a skill to follow-ups as the task, keyed to its subject', () => {
    const store = useAskStore()
    store.start('cafe wands', { followUp: false, skill: 'find-on-web' })
    store.apply({ type: 'answer', text: 'It has no street address yet.', places: [] })
    store.apply({ type: 'done' })

    expect(store.current).toMatchObject({ question: 'cafe wands', skill: 'find-on-web' })
    expect(store.history[0]).toEqual({ role: 'user', content: 'Find "cafe wands" on the web' })
  })

  it('tells follow-ups what the tools found', () => {
    const store = useAskStore()
    store.start('jyuuni clt', { followUp: false })
    const note = 'find_place_on_web {"query":"Jyuuni, Charlotte"} → {"status":"not-found"}'
    store.apply({ type: 'answer', text: 'Its page is walled off.', places: [], notes: [note] })
    store.apply({ type: 'done' })

    expect(store.history[1].content).toBe(`Its page is walled off.\nTools found:\n${note}`)
  })

  it('keeps the route and canvas an answer saved', () => {
    const store = useAskStore()
    store.start('plan a ride around manhattan', { followUp: false })
    store.apply({ type: 'route', id: 'r1', name: 'Manhattan loop', mode: 'cycling', distance: 52000, duration: 12000 })
    store.apply({ type: 'canvas', id: 'c1', name: 'Manhattan loop' })
    expect(store.current).toMatchObject({ route: { id: 'r1', name: 'Manhattan loop' }, canvas: { id: 'c1' } })
  })

  it('fills in a lookup\'s place as it reads, and lets the answer replace it', () => {
    const store = useAskStore()
    const draft = (name: string) => ({ id: 'web/1', name: { value: name } }) as unknown as PlaceDraft
    store.start('homestretch bar', { followUp: false, skill: 'find-on-web' })
    store.apply({ type: 'draft', id: 'run', place: draft('Homestretch') })
    store.apply({ type: 'draft', id: 'run', place: draft('Homestretch Bar') })
    expect(Object.values(store.current!.drafts!)).toEqual([draft('Homestretch Bar')])

    store.apply({ type: 'draft', id: 'run', place: null })
    expect(store.current!.drafts).toEqual({})

    store.apply({ type: 'draft', id: 'run', place: draft('Homestretch Bar') })
    store.apply({ type: 'answer', text: 'It is on Kings Highway.', places: [] })
    store.apply({ type: 'done' })
    expect(store.current!.drafts).toBeUndefined()
  })

  it('keeps earlier exchanges only for a follow-up', () => {
    const store = useAskStore()
    store.start('first', { followUp: false })
    store.apply({ type: 'done' })
    store.start('second', { followUp: true })
    expect(store.exchanges.map(e => e.question)).toEqual(['first', 'second'])
    store.start('fresh', { followUp: false })
    expect(store.exchanges.map(e => e.question)).toEqual(['fresh'])
  })

  it('reports a question that ends while Ask is closed, until Ask opens', () => {
    const store = useAskStore()
    store.enter()
    store.start('coffee near me', { followUp: false })
    store.leave()
    store.apply({ type: 'answer', text: 'Try Devoción.', places: [] })
    store.apply({ type: 'done' })
    expect(store.unseen).toBe('done')

    store.enter()
    expect(store.unseen).toBeNull()
  })

  it('keeps a failure unseen when the stream closes after it', () => {
    const store = useAskStore()
    store.start('coffee near me', { followUp: false })
    store.fail("Couldn't answer that")
    store.apply({ type: 'done' })
    expect(store.unseen).toBe('error')
    expect(store.current?.status).toBe('error')
  })

  it('reports nothing for a question answered on screen', () => {
    const store = useAskStore()
    store.enter()
    store.start('coffee near me', { followUp: false })
    store.apply({ type: 'done' })
    expect(store.unseen).toBeNull()
  })
})
