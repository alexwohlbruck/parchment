import { registrationMode } from '../../config'
import type { Language } from '../../lib/i18n/i18n.types'
import {
  createOpenRegistrationUser,
  fetchSessionUserByEmail,
  fetchUserByEmail,
  hasUsers,
} from '../user/user.service'
import { sendEmailVerificationCode } from './auth.service'
import { createServerToken, validateServerToken } from './token.service'

/** The fixed OTP for the store-review tester account, or null when the bypass is off. */
function appTesterCode(email: string): string | null {
  const { APP_TESTER_EMAIL: testerEmail, APP_TESTER_CODE: code } = process.env
  if (!testerEmail || !code || !/^\d{8}$/.test(code)) return null
  return email === testerEmail ? code : null
}

export type SignInCodeRequest = 'sent' | 'send-failed' | 'user-not-found'

/**
 * Issues a one-time code for the address and emails it. An unknown address gets
 * an account, unless registration is by invite and the instance already has users.
 */
export async function requestSignInCode(
  email: string,
  language: Language,
): Promise<SignInCodeRequest> {
  let user = await fetchUserByEmail(email)

  if (!user) {
    if (registrationMode === 'invite') {
      const hasAnyUsers = await hasUsers()
      if (hasAnyUsers) return 'user-not-found'
    }
    user = await createOpenRegistrationUser(email)
  }

  const testerCode = appTesterCode(user.email)
  const isAppTester = testerCode !== null

  const verificationCode = await createServerToken(
    'otp',
    user.id,
    testerCode ?? undefined,
  )
  const emailSuccess = isAppTester
    ? true
    : await sendEmailVerificationCode(
        user.email,
        verificationCode,
        user.id,
        language,
      )

  return emailSuccess ? 'sent' : 'send-failed'
}

/** The user a one-time code signs in, or why it does not. */
export async function redeemSignInCode(email: string, code: string) {
  const user = await fetchSessionUserByEmail(email)
  if (!user) return { rejected: 'user-not-found' as const }

  const validation = await validateServerToken(code, 'otp', user.id)
  if (validation !== 'valid') {
    return { rejected: validation === 'expired' ? ('expired' as const) : ('invalid' as const) }
  }

  return { user }
}
