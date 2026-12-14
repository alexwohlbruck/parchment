import { api } from '@/lib/api'
import { beginStepUp, type StepUpProof } from '@/services/auth/step-up.service'

export const beginDeletionStepUp = (method?: 'email') => beginStepUp('/users/me/delete/step-up', method)

/** Deletes the signed-in account on the server. Throws with the server's message when it refuses. */
export async function deleteServerAccount(proof: StepUpProof): Promise<void> {
  await api.delete('/users/me', { data: { confirm: 'delete-my-account', ...proof } })
}
