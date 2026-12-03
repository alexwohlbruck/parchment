import { Context } from 'elysia'
import { lucia } from '../../lucia'
import { eq, and, ne } from 'drizzle-orm'
import {
  generateAuthenticationOptions,
  generateRegistrationOptions,
} from '@simplewebauthn/server'
import { db } from '../../db'
import { appName, origins, isSelfHosted } from '../../config'
import { User } from '../../schema/users.schema'
import { Passkey, passkeys } from '../../schema/passkeys.schema'
import { usersToRoles } from '../../schema/users-roles.schema'
import { Permission, permissions } from '../../schema/permissions.schema'
import { roleToPermissions } from '../../schema/roles-permissions.schema'
import { AuthenticatorTransportFuture } from '@simplewebauthn/types'
import { sessions } from '../../schema/sessions.schema'
import { sendMail } from '../email/mailer.service'
import { resolveEmailLanguage } from '../user/user-preferences.service'
import type { Language } from '../../lib/i18n/i18n.types'
import { isEmailConfigured } from '../../config/mailer.config'
import { roles } from '../../schema/roles.schema'
import { rotateAllForUser } from '../identity/device-wrap-secrets.service'
import { derivePrfSalt, bytesToBase64url } from '../../lib/auth/passkey-prf'
import { wrappedMasterKeys } from '../../schema/wrapped-master-keys.schema'
import { logger } from '../../lib/logger'
import {
  closeSessions,
  closeUserConnections,
} from '../realtime/registry.service'

export { hasPermission } from '../../lib/auth/permissions'

/**
 * Send a one-time verification code to a user's email inbox
 * @param email Email address of the user
 * @param code Code to send
 * @param userId Recipient, when known — their saved language wins over the request's
 * @param requestLanguage Language of the request that triggered the send
 * @returns Whether email was successfully sent
 */
export async function sendEmailVerificationCode(
  email: string,
  code: string,
  userId: string | null = null,
  requestLanguage?: Language,
) {
  if (process.env.NODE_ENV === 'development' || !isEmailConfigured) {
    logger.debug(`One time verification code: ${code}`)
  }
  await sendMail({
    to: email,
    template: 'verification-code',
    data: {
      code,
    },
    language: await resolveEmailLanguage(userId, requestLanguage),
  })
  return true
}
