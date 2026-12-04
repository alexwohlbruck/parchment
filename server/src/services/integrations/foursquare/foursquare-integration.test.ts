import { describe, expect, it, mock } from 'bun:test'

const budgetedFetch = mock(async (_id: string, _url: string, init: any) =>
  Response.json({
    results: [{ fsq_place_id: 'p1', name: `Café ${init.headers['Accept-Language']}` }],
  }),
)
mock.module('../core/upstream-budget', () => ({ budgetedFetch }))

const { FoursquareIntegration } = await import('./foursquare-integration')
import {
  IntegrationCapabilityId,
  IntegrationId,
} from '../../../types/integration.types'
import { SOURCE } from '../../../constants/sources'

describe('FoursquareIntegration', () => {
  it('declares the expected id, source and capabilities', () => {
    const fsq = new FoursquareIntegration()
    expect(fsq.integrationId).toBe(IntegrationId.FOURSQUARE)
    expect(fsq.sources).toEqual([SOURCE.FOURSQUARE])
    expect(fsq.capabilityIds).toEqual([
      IntegrationCapabilityId.SEARCH,
      IntegrationCapabilityId.PLACE_INFO,
    ])
    expect(fsq.capabilities.search?.searchPlaces).toBeInstanceOf(Function)
    expect(fsq.capabilities.placeInfo?.getPlaceInfo).toBeInstanceOf(Function)
  })

  it('validates config requires an api key', () => {
    const fsq = new FoursquareIntegration()
    expect(fsq.validateConfig({ apiKey: '' })).toBe(false)
    expect(fsq.validateConfig({ apiKey: 'fsq-key' })).toBe(true)
  })

  it('short-circuits capabilities safely when no api key is configured', async () => {
    const fsq = new FoursquareIntegration()
    // Not initialized → no network call, empty/null results.
    expect(await fsq.capabilities.search!.searchPlaces('coffee', 40, -74)).toEqual(
      [],
    )
    expect(await fsq.capabilities.placeInfo!.getPlaceInfo('abc')).toBeNull()
    expect(
      await fsq.matchPlace('Joe’s Pizza', {
        address: '7 Carmine St',
        city: 'New York',
        cc: 'US',
      }),
    ).toBeNull()
  })

  it('testConnection fails cleanly without an api key', async () => {
    const fsq = new FoursquareIntegration()
    const result = await fsq.testConnection({ apiKey: '' })
    expect(result.success).toBe(false)
  })

  it('caches search results per language', async () => {
    const fsq = new FoursquareIntegration()
    fsq.initialize({ apiKey: 'fsq-key' })
    const search = fsq.capabilities.search!.searchPlaces

    const english = await search('cafe', 40, -74, { language: 'en-US' } as any)
    const spanish = await search('cafe', 40, -74, { language: 'es-ES' } as any)
    await search('cafe', 40, -74, { language: 'es-ES' } as any)

    expect(budgetedFetch).toHaveBeenCalledTimes(2)
    expect(english[0].name?.value).not.toEqual(spanish[0].name?.value)
  })
})
