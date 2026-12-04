/** A price in minor units as "$5", "$4.50" or "EUR 5". */
export function formatPrice(amount: number, currency: string): string {
  const formatted = (amount / 100).toFixed(2).replace(/\.00$/, '')
  const symbol = currency === 'usd' ? '$' : currency.toUpperCase() + ' '
  return `${symbol}${formatted}`
}

export function billingIntervalKey(interval: string): 'settings.billing.perYear' | 'settings.billing.perMonth' {
  return interval === 'year' ? 'settings.billing.perYear' : 'settings.billing.perMonth'
}
