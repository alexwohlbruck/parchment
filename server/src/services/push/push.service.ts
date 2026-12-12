import { pushConfig } from '../../config/push.config'
import { logger } from '../../lib/logger'
import { pushFamily, tokenKindFor, type PushMessage } from '../../lib/push/push-payload'
import { retryDelayMs, type PushOutcome } from '../../lib/push/push-response'
import type { PushTokenRow } from '../../schema/push-tokens.schema'
import type { DevicePlatform, PushAvailability } from '../../types/devices.types'
import { ApnsClient } from './apns.client'
import { FcmClient } from './fcm.client'
import { RelayClient } from './relay.client'
import { deletePushTokenById, pushTokensForDevice } from './push-tokens.service'

const apns = pushConfig.apns ? new ApnsClient(pushConfig.apns) : null
const fcm = pushConfig.fcm ? new FcmClient(pushConfig.fcm) : null
const relay = pushConfig.relayUrl ? new RelayClient(pushConfig.relayUrl) : null

export function pushAvailability(): PushAvailability {
  return { ios: !!(apns || relay), android: !!(fcm || relay) }
}

export type SendResult = PushOutcome | 'no-route'

interface PushTarget {
  userId: string
  id: string
  platform: DevicePlatform
}

/** The token a message would use on this device, or null when it has no route. */
export function routeFor(
  device: Pick<PushTarget, 'platform'>,
  tokens: PushTokenRow[],
  type: PushMessage['type'],
): PushTokenRow | null {
  if (!pushAvailability()[pushFamily(device.platform)]) return null
  const kind = tokenKindFor(device.platform, type)
  const token = tokens.find((t) => t.kind === kind)
  if (!token) return null
  if (type === 'locate' && !token.capabilities.includes('locate')) return null
  return token
}

export async function canLocate(device: PushTarget): Promise<boolean> {
  if (!pushAvailability()[pushFamily(device.platform)]) return false
  const tokens = await pushTokensForDevice(device.userId, device.id)
  return routeFor(device, tokens, 'locate') !== null
}

export async function sendToDevice(device: PushTarget, message: PushMessage): Promise<SendResult> {
  return sendWithTokens(device, await pushTokensForDevice(device.userId, device.id), message)
}

/** As `sendToDevice`, with tokens read earlier: for a device whose rows are about to be deleted. */
export async function sendWithTokens(
  device: Pick<PushTarget, 'platform'>,
  tokens: PushTokenRow[],
  message: PushMessage,
): Promise<SendResult> {
  const token = routeFor(device, tokens, message.type)
  if (!token) return 'no-route'

  let outcome = await attempt(token, message, device.platform)
  if (outcome.outcome === 'retry') {
    await Bun.sleep(retryDelayMs(outcome.retryAfter))
    outcome = await attempt(token, message, device.platform)
  } else if (outcome.outcome === 'reauth') {
    apns?.invalidateJwt()
    fcm?.invalidateAccessToken()
    outcome = await attempt(token, message, device.platform)
  }

  if (outcome.outcome === 'invalid-token') await deletePushTokenById(token.id)
  logger.info(
    {
      requestId: 'requestId' in message ? message.requestId : undefined,
      kind: message.type,
      result: outcome.outcome,
    },
    'Push sent',
  )
  return outcome.outcome
}

async function attempt(
  token: PushTokenRow,
  message: PushMessage,
  platform: DevicePlatform,
): Promise<{ outcome: PushOutcome; retryAfter: string | null }> {
  try {
    if (token.kind === 'fcm') {
      if (fcm) return await fcm.send(token.token, message)
    } else if (apns) {
      return await apns.send(token.token, token.environment ?? 'production', message, platform)
    }
    if (relay) return await relay.send(token.kind, token.token, token.environment, message, platform)
    return { outcome: 'failed', retryAfter: null }
  } catch (err) {
    logger.warn({ err: (err as Error).message, kind: message.type }, 'Push transport error')
    return { outcome: 'retry', retryAfter: null }
  }
}
