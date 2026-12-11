/**
 * Friends Service
 * 
 * API client for friends-related operations
 */

import { api } from '@/lib/api'
import { signFederationEnvelope } from '@/services/identity/identity.service'
import { apiErrorMessage } from '@/lib/network-errors'

export interface Friendship {
  id: string
  userId: string
  friendHandle: string
  friendSigningKey: string | null
  friendEncryptionKey: string | null
  friendName: string | null
  friendPicture: string | null
  status: 'accepted'
  establishedAt: string | null
  createdAt: string
  /** They share with you only when you ask, so they never appear on your map. */
  locationOnRequest?: boolean
}

export interface FriendInvitation {
  id: string
  fromHandle: string
  toHandle: string
  localUserId: string | null
  direction: 'incoming' | 'outgoing'
  status: 'pending' | 'accepted' | 'rejected' | 'cancelled'
  originServer: string
  signature: string | null
  createdAt: string
  expiresAt: string | null
}

export interface RemoteUserInfo {
  handle: string
  signingKey: string
  encryptionKey: string
  inbox: string
  name?: string
  picture?: string
}

/**
 * Get list of friends
 */
export async function getFriends(): Promise<Friendship[]> {
  const response = await api.get<{ friends: Friendship[] }>('/friends')
  return response.data.friends
}

/**
 * Get pending invitations
 */
export async function getInvitations(
  direction?: 'incoming' | 'outgoing',
): Promise<FriendInvitation[]> {
  const params = direction ? { direction } : {}
  const response = await api.get<{ invitations: FriendInvitation[] }>(
    '/friends/invitations',
    { params },
  )
  return response.data.invitations
}

/**
 * Send a friend invitation
 */
export async function sendInvitation(
  handle: string,
  myHandle: string,
): Promise<{ success: boolean; invitation?: FriendInvitation; error?: string }> {
  try {
    const envelope = await signFederationEnvelope('FRIEND_INVITE', myHandle, handle)

    const response = await api.post<{ invitation: FriendInvitation }>(
      '/friends/invite',
      { handle, ...envelope },
    )

    return { success: true, invitation: response.data.invitation }
  } catch (error) {
    return {
      success: false,
      error: apiErrorMessage(error, 'Failed to send invitation'),
    }
  }
}

/**
 * Accept a friend invitation
 */
export async function acceptInvitation(
  invitationId: string,
  myHandle: string,
  theirHandle: string,
): Promise<{ success: boolean; error?: string }> {
  try {
    const envelope = await signFederationEnvelope('FRIEND_ACCEPT', myHandle, theirHandle)

    await api.post(`/friends/invitations/${invitationId}/accept`, envelope)
    return { success: true }
  } catch (error) {
    return {
      success: false,
      error: apiErrorMessage(error, 'Failed to accept invitation'),
    }
  }
}

/**
 * Reject a friend invitation
 */
export async function rejectInvitation(
  invitationId: string,
  myHandle?: string,
  theirHandle?: string,
): Promise<{ success: boolean; error?: string }> {
  try {
    const envelope =
      myHandle && theirHandle
        ? await signFederationEnvelope('FRIEND_REJECT', myHandle, theirHandle)
        : {}

    await api.post(`/friends/invitations/${invitationId}/reject`, envelope)
    return { success: true }
  } catch (error) {
    return {
      success: false,
      error: apiErrorMessage(error, 'Failed to reject invitation'),
    }
  }
}

/**
 * Cancel an outgoing invitation
 */
export async function cancelInvitation(
  invitationId: string,
): Promise<{ success: boolean; error?: string }> {
  try {
    await api.delete(`/friends/invitations/${invitationId}`)
    return { success: true }
  } catch (error) {
    return {
      success: false,
      error: apiErrorMessage(error, 'Failed to cancel invitation'),
    }
  }
}

export async function removeFriend(
  handle: string,
  myHandle?: string,
): Promise<{ success: boolean; error?: string }> {
  try {
    const revoke = myHandle
      ? await signFederationEnvelope('RELATIONSHIP_REVOKE', myHandle, handle).catch(
          () => null,
        )
      : null
    await api.delete(`/friends/${encodeURIComponent(handle)}`, {
      params: revoke
        ? {
            revoke_signature: revoke.signature,
            revoke_nonce: revoke.nonce,
            revoke_timestamp: revoke.timestamp,
          }
        : undefined,
    })
    return { success: true }
  } catch (error) {
    return {
      success: false,
      error: apiErrorMessage(error, 'Failed to remove friend'),
    }
  }
}

/**
 * Resolve a handle to user info
 */
export async function resolveHandle(
  handle: string,
): Promise<RemoteUserInfo | null> {
  try {
    const response = await api.get<RemoteUserInfo>(
      `/friends/resolve/${encodeURIComponent(handle)}`,
    )
    return response.data
  } catch {
    return null
  }
}

/**
 * Sync friend public keys from their servers
 * This fixes key drift issues when keys are regenerated
 */
export async function syncFriendKeys(): Promise<{
  results: Array<{ handle: string; updated: boolean; error?: string }>
}> {
  const response = await api.post<{
    results: Array<{ handle: string; updated: boolean; error?: string }>
  }>('/friends/sync-keys')
  return response.data
}

