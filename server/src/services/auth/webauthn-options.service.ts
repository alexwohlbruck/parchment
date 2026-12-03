import { eq, and } from 'drizzle-orm'
import {
  generateAuthenticationOptions,
  generateRegistrationOptions,
} from '@simplewebauthn/server'
import { db } from '../../db'
import { appName, origins } from '../../config'
import { User } from '../../schema/users.schema'
import { Passkey, passkeys } from '../../schema/passkeys.schema'
import { AuthenticatorTransportFuture } from '@simplewebauthn/types'
import { derivePrfSalt, bytesToBase64url } from '../../lib/auth/passkey-prf'
import { wrappedMasterKeys } from '../../schema/wrapped-master-keys.schema'

// Webauthn relaying party information
export const rpName = appName

export const rpID = origins.clientHostname.replace(/:\d+$/, '') // Remove port number

/**
 * Create an webauthn-compliant options object to register or authenticate a passkey.
 *
 * Registration declares the WebAuthn `prf` extension with an EMPTY
 * object — no `eval`. This is the canonical reliable pattern:
 *
 *   create → extensions.prf = {}       (just "please enable PRF")
 *   get    → extensions.prf.eval.first = <salt>   (actually evaluate)
 *
 * Including `prf.eval` during create causes authenticators that can't
 * evaluate in-band (Chrome ≤146 + Windows Hello, older Chrome + Touch
 * ID, some FIDO2 keys) to silently drop the entire PRF extension,
 * leaving the resulting credential PRF-disabled forever. We learned
 * this the hard way — see the Feb 2026 incident notes in the passkey
 * handoff doc. The eval always happens in a follow-up assertion
 * request built by `generatePrfEnrollOptionsForCredential` /
 * `generatePrfAssertionOptions` below.
 */
export async function generateWebauthnOptions(
  method: 'register' | 'authenticate',
  userId?: string,
  userName?: string,
) {
  switch (method) {
    case 'register':
      if (!userId || !userName)
        throw new Error(
          'User ID and username required for passkey registration.',
        )

      const existingPasskeys = (
        await db.select().from(passkeys).where(eq(passkeys.userId, userId))
      ).map((passkey: Passkey) => ({
        id: passkey.id,
        transports: passkey.transports.split(
          ',',
        ) as AuthenticatorTransportFuture[],
      }))

      const regOptions = await generateRegistrationOptions({
        rpID,
        rpName,
        userName,
        attestationType: 'none',
        excludeCredentials: existingPasskeys,
        authenticatorSelection: {
          residentKey: 'required',
          userVerification: 'required',
        },
      })

      // Ask the authenticator to BOTH enable PRF on the new credential
      // AND evaluate it in-band with the per-user salt. Capable
      // authenticators (iCloud Keychain, Chrome 132+ on macOS, Chrome
      // 147+ on Windows) return the PRF output in the registration
      // response — single biometric tap end-to-end. Less capable ones
      // set `prf.enabled = true` without emitting output, and the
      // client does a follow-up assertion. The key guarantee from the
      // spec: if the authenticator processes the extension at all,
      // `prf.enabled` is a reliable signal that PRF-on-get will work.
      return {
        ...regOptions,
        extensions: {
          ...(regOptions.extensions ?? {}),
          prf: {
            eval: {
              first: bytesToBase64url(derivePrfSalt()),
            },
          },
        },
      }
    case 'authenticate':
      // Include the PRF extension in SIGN-IN options too so a
      // recovery-enabled authenticator can evaluate PRF in-band
      // during the sign-in tap. If we get a PRF output back, the
      // client unwraps the user's seed without a second biometric.
      // Safe because the salt is constant (not user-specific) — we
      // don't need to know who's signing in yet.
      const authOptions = await generateAuthenticationOptions({
        rpID,
      })
      return {
        ...authOptions,
        extensions: {
          ...(authOptions.extensions ?? {}),
          prf: {
            eval: {
              first: bytesToBase64url(derivePrfSalt()),
            },
          },
        },
      }
  }
}

/**
 * PRF-enabled authentication options bound to ONE specific passkey the
 * user owns. Used when the user wants to *enable recovery* on an already-
 * registered passkey: the client triggers this ceremony, extracts the
 * PRF output, and posts a new wrapped-K_m slot. Returns 404 if the
 * credentialId doesn't belong to the caller.
 */
export async function generatePrfEnrollOptionsForCredential(
  userId: User['id'],
  credentialId: string,
) {
  const row = await db
    .select({
      id: passkeys.id,
      transports: passkeys.transports,
    })
    .from(passkeys)
    .where(and(eq(passkeys.userId, userId), eq(passkeys.id, credentialId)))
    .limit(1)
  if (!row[0]) return null

  const allowCredentials = [
    {
      id: row[0].id,
      transports: row[0].transports.split(
        ',',
      ) as AuthenticatorTransportFuture[],
    },
  ]

  const baseOptions = await generateAuthenticationOptions({
    rpID,
    allowCredentials,
    userVerification: 'required',
  })

  return {
    ...baseOptions,
    extensions: {
      ...(baseOptions.extensions ?? {}),
      prf: {
        eval: {
          first: bytesToBase64url(derivePrfSalt()),
        },
      },
    },
  }
}

/**
 * PRF-enabled authentication options for recovering a seed on a new
 * device. Caller MUST be authenticated (so we know which user's salt to
 * use and which credentials to allow). Restricts `allowCredentials` to
 * the user's passkeys that have wrapped-master-key slots — any other
 * passkey can't unwrap and would just waste a tap.
 */
export async function generatePrfAssertionOptions(userId: User['id']) {
  const rows = await db
    .select({
      id: passkeys.id,
      transports: passkeys.transports,
    })
    .from(passkeys)
    .innerJoin(
      wrappedMasterKeys,
      eq(wrappedMasterKeys.credentialId, passkeys.id),
    )
    .where(eq(passkeys.userId, userId))

  const allowCredentials = rows.map((row) => ({
    id: row.id,
    transports: row.transports.split(',') as AuthenticatorTransportFuture[],
  }))

  const baseOptions = await generateAuthenticationOptions({
    rpID,
    allowCredentials,
    userVerification: 'required',
  })

  return {
    ...baseOptions,
    extensions: {
      ...(baseOptions.extensions ?? {}),
      prf: {
        eval: {
          first: bytesToBase64url(derivePrfSalt()),
        },
      },
    },
  }
}
