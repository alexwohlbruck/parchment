import Elysia, { t } from 'elysia'
import { validateEvent, WebhookVerificationError } from '@polar-sh/sdk/webhooks'
import { requireAuth } from '../../middleware/auth.middleware'
import { billing } from '../../config'
import { fetchUser } from '../../services/user/user.service'
import { getSubscriptionStatus, getSubscriptionDetails, verifyAndSyncSubscription, assignTierRole, removeTierRole, linkPolarCustomer, findUserByPolarCustomerId } from '../../services/billing/subscription.service'
import { createCheckoutSession, getCustomerPortalUrl, getProductsInfo, resolveProductTier } from '../../services/billing/polar.service'
import { logger } from '../../lib/logger'
import { publish } from '../../services/realtime/event-bus.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import type { TranslateFn } from '../../lib/i18n/i18n.types'
import { apiError } from '../../lib/api/api-error'

const app = new Elysia({ prefix: '/subscriptions' }).use(i18nPlugin)

app.get(
  '/config',
  async () => {
    const products = billing.enabled ? await getProductsInfo() : null
    return { billingEnabled: billing.enabled, products }
  },
  {
    detail: {
      tags: ['Subscriptions'],
      summary: 'Get billing configuration and product info',
    },
  },
)

// Registered whether or not billing is on, so the API reference always lists
// them; with billing off they answer 404.
function requireBilling({ status, t }: { status: (code: 404, body: unknown) => unknown; t: TranslateFn }) {
  if (!billing.enabled) return status(404, apiError(t('errors.subscription.billingNotEnabled')))
}

// Webhook is unauthenticated — lives on the main app instance.
// Authenticated routes use a separate Elysia instance below.
app.post(
  '/webhook',
  async ({ body, request, status, t }) => {
    const rawBody = body as string
    const headers: Record<string, string> = {}
    request.headers.forEach((value, key) => {
      headers[key] = value
    })

    let event: ReturnType<typeof validateEvent>
    try {
      event = validateEvent(rawBody, headers, billing.webhookSecret)
    } catch (err) {
      if (err instanceof WebhookVerificationError) {
        logger.warn('Webhook signature verification failed')
        return status(400, { message: t('errors.subscription.invalidWebhookSignature') })
      }
      logger.warn({ errorName: (err as Error).name }, 'Webhook event validation failed')
      return status(400, { message: t('errors.subscription.invalidWebhookPayload') })
    }

    const { type, data } = event

    switch (type) {
      case 'subscription.active': {
        const polarCustomerId = data.customerId as string
        const productId = data.productId as string | undefined
        const metadataUserId = data.metadata?.parchmentUserId as
          | string
          | undefined

        const linkedUser = await findUserByPolarCustomerId(polarCustomerId)
        let userId = linkedUser?.id ?? metadataUserId

        if (linkedUser && metadataUserId && linkedUser.id !== metadataUserId) {
          logger.warn(
            { polarCustomerId, linkedUserId: linkedUser.id, metadataUserId },
            'Webhook: metadata userId conflicts with linked user — using linked user',
          )
          userId = linkedUser.id
        }

        if (!userId) {
          logger.warn(
            { polarCustomerId },
            'Webhook: no user found for subscription activation',
          )
          return status(200, { received: true })
        }

        await linkPolarCustomer(userId, polarCustomerId)

        const tier = productId ? resolveProductTier(productId) : null
        if (tier && tier !== 'free') {
          await assignTierRole(userId, tier)
        } else {
          // Fallback: unknown product, treat as premium for backward compat
          await assignTierRole(userId, 'premium')
          logger.warn({ productId }, 'Webhook: unknown productId, defaulting to premium')
        }

        publish('subscription:updated', { tier: tier ?? 'premium' }, {
          localUserIds: [userId],
          remoteHandles: [],
        })
        logger.info({ userId, polarCustomerId, tier }, 'Subscription activated')
        break
      }

      case 'subscription.canceled':
      case 'subscription.revoked': {
        const polarCustomerId = data.customerId as string
        const productId = data.productId as string | undefined
        const user = await findUserByPolarCustomerId(polarCustomerId)

        if (!user) {
          logger.warn(
            { polarCustomerId },
            `Webhook: no user found for ${type}`,
          )
          return status(200, { received: true })
        }

        const tier = productId ? resolveProductTier(productId) : null
        if (tier && tier !== 'free') {
          await removeTierRole(user.id, tier)
        } else {
          // Fallback: unknown product, remove both
          await removeTierRole(user.id, 'basic')
          await removeTierRole(user.id, 'premium')
        }

        // Get the user's current status after removal
        const currentStatus = await getSubscriptionStatus(user.id)
        publish('subscription:updated', { tier: currentStatus.tier }, {
          localUserIds: [user.id],
          remoteHandles: [],
        })
        logger.info(
          { userId: user.id, polarCustomerId, tier },
          `Subscription ${type.split('.')[1]}`,
        )
        break
      }

      default:
        logger.debug({ type }, 'Unhandled webhook event')
    }

    return { received: true }
  },
  {
    beforeHandle: requireBilling,
    parse: ({ request, contentType }) => {
      if (contentType === 'application/json') return request.text()
    },
    detail: {
      tags: ['Subscriptions'],
      summary: 'Handle Polar webhook events',
    },
  },
)

// Authenticated routes — each chains .use(requireAuth) individually
// so the webhook route above stays unauthenticated.
const authed = new Elysia().use(i18nPlugin).onBeforeHandle(requireBilling).use(requireAuth)

app.use(
  authed

    .post(
      '/checkout',
      async ({ user, body }) => {
        const fullUser = await fetchUser(user.id)
        const clientOrigin = process.env.CLIENT_ORIGIN || ''
        const defaultSuccessUrl = `${clientOrigin}/settings/account?checkout=success`
        let successUrl = defaultSuccessUrl
        if (body.successUrl) {
          try {
            const parsed = new URL(body.successUrl)
            const allowed = new URL(clientOrigin)
            if (parsed.origin === allowed.origin) {
              successUrl = body.successUrl
            }
          } catch {
            // invalid URL, use default
          }
        }
        const tier = body.tier ?? 'basic'

        // Map tier to product ID
        let productId: string
        if (tier === 'premium') {
          productId = billing.premiumProductId
        } else {
          productId = billing.basicProductId
        }

        if (!productId) {
          throw new Error('Product not configured for this tier')
        }

        const checkoutUrl = await createCheckoutSession(
          user.id,
          fullUser.email,
          successUrl,
          productId,
        )
        return { checkoutUrl }
      },
      {
        body: t.Object({
          tier: t.Optional(t.Union([t.Literal('basic'), t.Literal('premium')])),
          successUrl: t.Optional(t.String()),
        }),
        detail: {
          tags: ['Subscriptions'],
          summary: 'Create a Polar checkout session for subscription upgrade',
        },
      },
    )

    .get(
      '/portal',
      async ({ user, status, t }) => {
        const fullUser = await fetchUser(user.id)
        if (!fullUser.polarCustomerId) {
          return status(404, { message: t('errors.subscription.notFound') })
        }
        const portalUrl = await getCustomerPortalUrl(fullUser.polarCustomerId)
        return { portalUrl }
      },
      {
        detail: {
          tags: ['Subscriptions'],
          summary: 'Get Polar customer portal URL',
        },
      },
    )

    .get(
      '/status',
      async ({ user }) => {
        return getSubscriptionStatus(user.id)
      },
      {
        detail: {
          tags: ['Subscriptions'],
          summary: 'Get current subscription status',
        },
      },
    )

    .get(
      '/details',
      async ({ user }) => {
        const details = await getSubscriptionDetails(user.id)
        return { details }
      },
      {
        detail: {
          tags: ['Subscriptions'],
          summary: 'Get rich subscription details from Polar',
        },
      },
    )

    .post(
      '/verify',
      async ({ user }) => {
        const fullUser = await fetchUser(user.id)
        const result = await verifyAndSyncSubscription(user.id, fullUser.email)
        if (result) return result
        return getSubscriptionStatus(user.id)
      },
      {
        detail: {
          tags: ['Subscriptions'],
          summary: 'Verify subscription status directly with Polar',
        },
      },
    ),
)

export default app
