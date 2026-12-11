import { beforeEach, describe, expect, mock, test } from 'bun:test'
import { createTestApp, req } from '../../test/app'

const getPublicCollectionByToken = mock(async (_token: string): Promise<unknown> => null)
const getPublicRouteByToken = mock(async (_token: string): Promise<unknown> => null)
const getPublicCanvasByToken = mock(async (_token: string): Promise<unknown> => null)
const lookupPlaceById = mock(async (..._args: unknown[]): Promise<unknown> => null)

mock.module('../../services/library/collection-public-link.service', () => ({ getPublicCollectionByToken }))
mock.module('../../services/library/routes.service', () => ({ getPublicRouteByToken }))
mock.module('../../services/library/canvases.service', () => ({ getPublicCanvasByToken }))
mock.module('../../services/place/place-lookup.service', () => ({ lookupPlaceById }))

const controller = (await import('./link-preview.controller')).default
const app = createTestApp(controller)

const preview = (link: string) => req(app).get(`/link-preview?url=${encodeURIComponent(link)}`)

beforeEach(() => {
  for (const fn of [getPublicCollectionByToken, getPublicRouteByToken, getPublicCanvasByToken, lookupPlaceById]) {
    fn.mockReset()
    fn.mockImplementation(async () => null)
  }
})

describe('GET /link-preview', () => {
  test('a public collection shows its name and description', async () => {
    getPublicCollectionByToken.mockImplementation(async () => ({
      collection: { name: 'Coffee', description: 'Weekend spots' },
      bookmarks: [],
    }))
    const res = await preview('https://map.parchment.app/shared/tok-1')
    expect(res.status).toBe(200)
    expect(getPublicCollectionByToken).toHaveBeenCalledWith('tok-1')
    expect(res.body).toMatchObject({
      title: 'Coffee',
      description: 'Weekend spots',
      url: 'https://map.parchment.app/shared/tok-1',
      image: 'https://map.parchment.app/icons/pwa-512.png',
    })
    expect(res.body.meta).toContain('<meta property="og:title" content="Coffee" />')
  })

  test('a public route summarises its distance and time', async () => {
    getPublicRouteByToken.mockImplementation(async () => ({ body: { name: 'River loop' }, distance: 5000, duration: 2700 }))
    const res = await preview('https://map.parchment.app/r/tok')
    expect(res.body).toMatchObject({ title: 'River loop', description: '3.1 mi · 45 min' })
  })

  test('an OSM place shows its name and address', async () => {
    lookupPlaceById.mockImplementation(async () => ({
      name: { value: 'Romare Bearden Park' },
      address: { value: { formatted: '300 S Church St, Charlotte' } },
    }))
    const res = await preview('https://map.parchment.app/place/way/42')
    expect(lookupPlaceById).toHaveBeenCalledWith('osm', 'way/42', { language: 'en-US' })
    expect(res.body).toMatchObject({ title: 'Romare Bearden Park', description: '300 S Church St, Charlotte' })
  })

  test('a private or revoked item names nothing', async () => {
    for (const path of ['/shared/gone', '/r/gone', '/c/gone', '/place/node/1']) {
      const res = await preview(`https://map.parchment.app${path}`)
      expect(res.body).toMatchObject({ title: 'Shared on Parchment', description: 'Open this link to see it in Parchment' })
    }
  })

  test('a dropped pin and directions need no lookup', async () => {
    const pin = await preview('https://map.parchment.app/place/coords/35.2/-80.8')
    expect(pin.body).toMatchObject({ title: 'Dropped pin', description: '35.20000, -80.80000' })
    const directions = await preview('https://map.parchment.app/directions?wp=35.2,-80.8,Home&wp=35.3,-80.7,Work')
    expect(directions.body).toMatchObject({ title: 'Directions to Work', description: 'From Home to Work' })
    expect(lookupPlaceById).not.toHaveBeenCalled()
  })

  test('answers in the language asked for', async () => {
    const res = await req(app).get(`/link-preview?url=${encodeURIComponent('https://map.parchment.app/place/coords/35.2/-80.8')}`, {
      headers: { 'accept-language': 'es-ES' },
    })
    expect(res.body.title).toBe('Marcador')
  })

  test('refuses anything but a web link', async () => {
    const res = await preview('javascript:alert(1)')
    expect(res.status).toBe(400)
  })
})
