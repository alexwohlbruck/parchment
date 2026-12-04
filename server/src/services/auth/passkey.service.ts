import { and, eq } from 'drizzle-orm'
import {
  verifyAuthenticationResponse,
  verifyRegistrationResponse,
} from '@simplewebauthn/server'
import type {
  AuthenticationResponseJSON,
  AuthenticatorTransportFuture,
  RegistrationResponseJSON,
} from '@simplewebauthn/types'
import { db } from '../../db'
import { origins } from '../../config'
import { type Passkey, passkeys } from '../../schema/passkeys.schema'
import { passkeyNameFromAAGUID } from '../../lib/auth/passkey-aaguid'
import { toPasskeySummary } from '../../lib/auth/passkey-summary'
import type { PasskeySummary } from '../../types/passkey.types'
import { fetchUser } from '../user/user.service'
import { rpID } from './webauthn-options.service'

export interface PasskeyRegistration {
  userId: string
  response: RegistrationResponseJSON & { name?: string }
  expectedChallenge: string
  userAgent?: string
}

/** Verifies an attestation and stores the credential. Null when it does not verify. */
export async function registerPasskey({
  userId,
  response,
  expectedChallenge,
  userAgent,
}: PasskeyRegistration): Promise<PasskeySummary | null> {
  const verification = await verifyRegistrationResponse({
    response,
    expectedChallenge,
    expectedOrigin: (origins.clientOrigin as string) ?? '',
    expectedRPID: rpID,
    requireUserVerification: true,
  })

  if (!verification.verified || !verification.registrationInfo) return null

  const {
    credentialID,
    credentialPublicKey,
    counter,
    credentialDeviceType,
    credentialBackedUp,
    aaguid,
  } = verification.registrationInfo

  // Named after the authenticator make, else "{OS} · {Browser}"; a client-sent name wins.
  const name = response.name?.trim() || passkeyNameFromAAGUID(aaguid, userAgent)

  const [passkey] = (
    await db
      .insert(passkeys)
      .values({
        id: credentialID,
        name,
        publicKey: Buffer.from(credentialPublicKey).toString('base64'),
        userId,
        counter,
        deviceType: credentialDeviceType,
        backedUp: credentialBackedUp,
        // Stored exactly as the client sent it.
        transports: response.response.transports as unknown as string,
      })
      .returning()
  )

  return toPasskeySummary(passkey)
}

export type PasskeyAssertionResult =
  | { rejected: 'passkey-not-found' }
  | { rejected: 'not-verified' }
  | { rejected?: undefined; passkey: Passkey; newCounter: number }

/** Checks a sign-in assertion against the stored credential. Writes nothing. */
export async function verifyPasskeyAssertion(
  response: AuthenticationResponseJSON,
  expectedChallenge: string,
): Promise<PasskeyAssertionResult> {
  const passkey = (
    await db.select().from(passkeys).where(eq(passkeys.id, response.id))
  )[0]

  if (!passkey) return { rejected: 'passkey-not-found' }

  const verification = await verifyAuthenticationResponse({
    response,
    expectedChallenge,
    expectedOrigin: origins.clientOrigin ?? '',
    expectedRPID: rpID,
    authenticator: {
      credentialID: passkey.id,
      credentialPublicKey: Buffer.from(passkey.publicKey, 'base64'),
      counter: passkey.counter,
      transports: passkey.transports.split(',') as AuthenticatorTransportFuture[],
    },
  })

  if (!verification.verified) return { rejected: 'not-verified' }
  return { passkey, newCounter: verification.authenticationInfo.newCounter }
}

/** Stores the signature counter from a verified assertion and returns the passkey's user. */
export async function recordPasskeySignIn(passkey: Passkey, newCounter: number) {
  await db
    .update(passkeys)
    .set({ counter: newCounter })
    .where(eq(passkeys.id, passkey.id))
  return fetchUser(passkey.userId)
}

export async function listPasskeys(userId: string) {
  const rows = await db.select().from(passkeys).where(eq(passkeys.userId, userId))
  return rows.map(toPasskeySummary)
}

export async function deletePasskey(userId: string, passkeyId: string): Promise<void> {
  await db
    .delete(passkeys)
    .where(and(eq(passkeys.id, passkeyId), eq(passkeys.userId, userId)))
}
