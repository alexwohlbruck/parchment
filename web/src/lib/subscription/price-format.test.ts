import { describe, expect, it } from 'vitest'
import { billingIntervalKey, formatPrice } from './price-format'

describe('formatPrice', () => {
  it('drops empty cents and keeps real ones', () => {
    expect(formatPrice(500, 'usd')).toBe('$5')
    expect(formatPrice(450, 'usd')).toBe('$4.50')
  })

  it('spells out currencies other than dollars', () => {
    expect(formatPrice(500, 'eur')).toBe('EUR 5')
  })
})

describe('billingIntervalKey', () => {
  it('is yearly only for a year', () => {
    expect(billingIntervalKey('year')).toBe('settings.billing.perYear')
    expect(billingIntervalKey('month')).toBe('settings.billing.perMonth')
  })
})
