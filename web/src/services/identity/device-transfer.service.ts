import { api } from '@/lib/api'
import type { SealedTransferPayload } from '@/lib/identity/device-transfer'

export interface TransferSession {
  sessionId: string
  receiverEphemeralPub: string
  senderEphemeralPub: string | null
  sealedSeed: string | null
  senderSignature: string | null
}

export async function createTransferSession(
  receiverEphemeralPub: string,
): Promise<{ sessionId: string; expiresAt: string }> {
  const response = await api.post<{ sessionId: string; expiresAt: string }>(
    '/device-transfer',
    { receiverEphemeralPub },
  )
  return response.data
}

export async function fetchTransferSession(sessionId: string): Promise<TransferSession> {
  const response = await api.get<TransferSession>(`/device-transfer/${sessionId}`, {
    // 425 is the expected "payload not uploaded yet" signal during
    // polling; 404 can occur briefly between session create and the
    // server's read-after-write. Neither is user-actionable.
    silentStatuses: [404, 425],
  } as Parameters<typeof api.get>[1])
  return response.data
}

export async function cancelTransferSession(sessionId: string): Promise<void> {
  await api.delete(`/device-transfer/${sessionId}`)
}

export async function uploadTransferPayload(
  sessionId: string,
  payload: SealedTransferPayload,
): Promise<void> {
  await api.post(`/device-transfer/${sessionId}/upload`, payload)
}
