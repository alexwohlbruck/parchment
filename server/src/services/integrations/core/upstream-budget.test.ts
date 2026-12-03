import { describe, test, expect } from 'bun:test'
import { UpstreamBudget, parseCaps } from './upstream-budget'

describe('parseCaps', () => {
  test('reads service=cap pairs and skips malformed ones', () => {
    expect(parseCaps('google-maps=5000, serpapi=0,bad,geoapify=-1,x=1.5')).toEqual({
      'google-maps': 5000,
      serpapi: 0,
    })
  })

  test('is empty when unset', () => {
    expect(parseCaps(undefined)).toEqual({})
  })
})

describe('UpstreamBudget', () => {
  const day = 86_400_000

  test('allows calls up to the cap, then refuses', () => {
    const budget = new UpstreamBudget({ esri: 2 })
    expect(budget.take('esri', 0)).toBe(true)
    expect(budget.take('esri', 1)).toBe(true)
    expect(budget.take('esri', 2)).toBe(false)
  })

  test('starts over at UTC midnight', () => {
    const budget = new UpstreamBudget({ esri: 1 })
    budget.take('esri', day - 1)
    expect(budget.take('esri', day - 1)).toBe(false)
    expect(budget.take('esri', day)).toBe(true)
  })

  test('leaves uncapped services and a cap of 0 alone', () => {
    const budget = new UpstreamBudget({ serpapi: 0 })
    for (let i = 0; i < 5; i++) {
      expect(budget.take('serpapi', 0)).toBe(true)
      expect(budget.take('wikipedia', 0)).toBe(true)
    }
  })

  test('counts each service separately', () => {
    const budget = new UpstreamBudget({ esri: 1, mapillary: 1 })
    budget.take('esri', 0)
    expect(budget.take('mapillary', 0)).toBe(true)
  })

  test('reports seconds until midnight', () => {
    expect(UpstreamBudget.resetsIn(day - 30_000)).toBe(30)
  })
})
