import { startAuthentication } from '@simplewebauthn/browser'
import type { StepUpChallenge, StepUpProof } from '@server/types/step-up.types'
import { api } from '@/lib/api'

export type { StepUpChallenge, StepUpProof }

/** Asks the server for a passkey prompt or an emailed code, before an action that needs a fresh sign-in. */
export async function beginStepUp(path: string, method?: 'email'): Promise<StepUpChallenge> {
  const response = await api.post<StepUpChallenge>(path, method ? { method } : {})
  return response.data
}

export async function assertPasskey(
  options: Extract<StepUpChallenge, { method: 'passkey' }>['options'],
): Promise<NonNullable<StepUpProof['passkey']>> {
  return startAuthentication(options)
}

/** The server's message for a failed request, or `fallback`. */
export function errorMessage(err: unknown, fallback: string): string {
  return (err as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
}
