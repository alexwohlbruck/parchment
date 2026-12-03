import { Polar } from '@polar-sh/sdk'
import { billing } from '../../config'
import { logger } from '../../lib/logger'
import { ProductInfo, Tier } from '../../types/subscription.types'

let polar: Polar | null = null

let cachedProducts: Record<string, { info: ProductInfo; fetchedAt: number }> = {}

const PRODUCT_CACHE_TTL = 60 * 60 * 1000 // 1 hour

export function clearProductCache() {
  cachedProducts = {}
}

export function getPolar(): Polar {
  if (!polar) {
    polar = new Polar({
      accessToken: billing.accessToken,
      server: billing.sandbox ? 'sandbox' : 'production',
    })
  }
  return polar
}

/**
 * Map a Polar product ID to its tier.
 */
export function resolveProductTier(productId: string): Tier | null {
  if (productId === billing.basicProductId) return 'basic'
  if (productId === billing.premiumProductId) return 'premium'
  return null
}

/**
 * Fetch product info for a single Polar product.
 */
async function fetchProductInfo(productId: string, tier: Tier): Promise<ProductInfo | null> {
  if (!productId) return null
  const cached = cachedProducts[productId]
  if (cached && Date.now() - cached.fetchedAt < PRODUCT_CACHE_TTL) return cached.info

  try {
    const product = await getPolar().products.get({ id: productId })

    // Filter to active fixed prices; take the last one (most recently created)
    // so price changes in Polar are picked up immediately.
    const fixedPrices = (product.prices ?? []).filter(
      (p: any) => p.amountType === 'fixed' && !p.isArchived,
    ) as { priceAmount: number; priceCurrency: string }[]
    const price = fixedPrices[fixedPrices.length - 1]

    let trialDays: number | null = null
    if (product.trialIntervalCount && product.trialInterval) {
      const multiplier: Record<string, number> = {
        day: 1,
        week: 7,
        month: 30,
        year: 365,
      }
      trialDays = product.trialIntervalCount * (multiplier[product.trialInterval] ?? 30)
    }

    const info: ProductInfo = {
      name: product.name,
      description: product.description ?? null,
      priceAmount: price?.priceAmount ?? 0,
      priceCurrency: price?.priceCurrency ?? 'usd',
      interval: product.recurringInterval ?? 'month',
      trialDays,
      tier,
    }

    cachedProducts[productId] = { info, fetchedAt: Date.now() }
    logger.debug({ productId, tier, priceAmount: info.priceAmount }, 'Fetched product info from Polar')
    return info
  } catch (err) {
    logger.warn({ err, productId }, 'Failed to fetch product info from Polar')
    return null
  }
}

/**
 * Fetch and cache the premium product info from Polar.
 */
export async function getProductInfo(): Promise<ProductInfo | null> {
  return fetchProductInfo(billing.premiumProductId, 'premium')
}

/**
 * Fetch and cache the basic product info from Polar.
 */
export async function getBasicProductInfo(): Promise<ProductInfo | null> {
  return fetchProductInfo(billing.basicProductId, 'basic')
}

/**
 * Fetch info for all configured products.
 */
export async function getProductsInfo(): Promise<{ basic: ProductInfo | null; premium: ProductInfo | null }> {
  const [basic, premium] = await Promise.all([
    getBasicProductInfo(),
    getProductInfo(),
  ])
  return { basic, premium }
}

export async function createCheckoutSession(
  userId: string,
  userEmail: string,
  successUrl: string,
  productId?: string,
) {
  const targetProductId = productId ?? billing.premiumProductId
  const base = {
    products: [targetProductId],
    metadata: { parchmentUserId: userId },
    successUrl,
  }
  try {
    const checkout = await getPolar().checkouts.create({
      ...base,
      customerEmail: userEmail,
    })
    return checkout.url
  } catch {
    const checkout = await getPolar().checkouts.create(base)
    return checkout.url
  }
}

export async function getCustomerPortalUrl(polarCustomerId: string) {
  const session = await getPolar().customerSessions.create({
    customerId: polarCustomerId,
  })
  return session.customerPortalUrl
}

// ── Role assignment ─────────────────────────────────────────────────────
