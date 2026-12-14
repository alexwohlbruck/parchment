import { api } from '@/lib/api'
import { beginStepUp, errorMessage, type StepUpProof } from '@/services/auth/step-up.service'

export const beginResetStepUp = (method?: 'email') => beginStepUp('/users/me/identity/reset/step-up', method)

/**
 * Server-side reset of the user's federation identity and all seed-encrypted
 * data, the last resort when every path back to the seed is lost.
 */
export async function resetServerIdentity(proof: StepUpProof): Promise<{ success: boolean; error?: string }> {
  try {
    await api.post('/users/me/identity/reset', { confirm: 'erase-all-my-data', ...proof })
    return { success: true }
  } catch (err: unknown) {
    return { success: false, error: errorMessage(err, err instanceof Error ? err.message : 'Reset failed') }
  }
}
