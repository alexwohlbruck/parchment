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

/** Polar data for an admin; every field is empty when the user has never subscribed. */
export type UserBilling = {
  customer?: { email: string; name: string | null; avatarUrl: string | null }
  subscription: {
    id: string
    status: string
    tier: Tier
    productName: string
    amount: number
    currency: string
    interval: string
    currentPeriodStart: string | null
    currentPeriodEnd: string | null
    cancelAtPeriodEnd: boolean
    canceledAt: string | null
    startedAt: string | null
  } | null
  orders: Array<{
    id: string
    status: string
    amount: number
    currency: string
    createdAt: string | null
    billingReason: string | null
  }>
  portalUrl: string | null
}
