export type Tier = 'free' | 'basic' | 'premium'

export type ProductInfo = {
  name: string
  description: string | null
  priceAmount: number
  priceCurrency: string
  interval: string
  trialDays: number | null
  tier: Tier
}
