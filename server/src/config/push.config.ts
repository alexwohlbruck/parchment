import { logger } from '../lib/logger'

export interface ApnsConfig {
  keyId: string
  teamId: string
  privateKey: string
  bundleId: string
}

export interface FcmServiceAccount {
  client_email: string
  private_key: string
  token_uri?: string
}

export interface FcmConfig {
  projectId: string
  serviceAccount: FcmServiceAccount
}

function readApns(env: NodeJS.ProcessEnv): ApnsConfig | null {
  const { APNS_KEY_ID, APNS_TEAM_ID, APNS_PRIVATE_KEY, APNS_BUNDLE_ID } = env
  if (!APNS_KEY_ID || !APNS_TEAM_ID || !APNS_PRIVATE_KEY || !APNS_BUNDLE_ID) return null
  return {
    keyId: APNS_KEY_ID,
    teamId: APNS_TEAM_ID,
    privateKey: APNS_PRIVATE_KEY.replace(/\\n/g, '\n'),
    bundleId: APNS_BUNDLE_ID,
  }
}

function readFcm(env: NodeJS.ProcessEnv): FcmConfig | null {
  const { FCM_PROJECT_ID, FCM_SERVICE_ACCOUNT } = env
  if (!FCM_PROJECT_ID || !FCM_SERVICE_ACCOUNT) return null
  try {
    const serviceAccount = JSON.parse(
      Buffer.from(FCM_SERVICE_ACCOUNT, 'base64').toString('utf8'),
    ) as FcmServiceAccount
    if (!serviceAccount.client_email || !serviceAccount.private_key) throw new Error('incomplete')
    return { projectId: FCM_PROJECT_ID, serviceAccount }
  } catch {
    logger.warn('FCM_SERVICE_ACCOUNT is not base64-encoded service account JSON — Android push disabled')
    return null
  }
}

export function readPushConfig(env: NodeJS.ProcessEnv = process.env) {
  return {
    apns: readApns(env),
    fcm: readFcm(env),
    relayUrl: env.PUSH_RELAY_URL?.replace(/\/+$/, '') || null,
  }
}

export type PushConfig = ReturnType<typeof readPushConfig>

export const pushConfig = readPushConfig()
