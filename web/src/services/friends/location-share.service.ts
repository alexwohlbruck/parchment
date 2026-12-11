import { isAxiosError } from 'axios'
import { api } from '@/lib/api'
import { createSharedComposable } from '@vueuse/core'
import type { RequestAnswer, RequestReason } from '@/types/devices.types'

export interface LocationShareConfig {
  id: string
  userId: string
  friendHandle: string
  enabled: boolean
  expiresAt: Date | null
}

type LocationShareConfigResponse = Omit<LocationShareConfig, 'expiresAt'> & {
  expiresAt: string | null
}

function toShareConfig(raw: LocationShareConfigResponse): LocationShareConfig {
  return { ...raw, expiresAt: raw.expiresAt ? new Date(raw.expiresAt) : null }
}

function locationService() {
  /** Sharing config for every friend with an unexpired share. */
  async function getE2eeConfigs(): Promise<LocationShareConfig[]> {
    const { data } = await api.get('/location/e2ee/config')
    return (data.configs as LocationShareConfigResponse[]).map(toShareConfig)
  }

  /** Share with a friend until `expiresAt`, or until turned off when it is null. */
  async function setE2eeConfig(
    friendHandle: string,
    config: { enabled?: boolean; expiresAt?: Date | null },
  ): Promise<LocationShareConfig> {
    const { data } = await api.post('/location/e2ee/config', {
      friendHandle,
      enabled: config.enabled,
      expiresAt: config.expiresAt?.toISOString() ?? null,
    })
    return toShareConfig(data.config)
  }

  /**
   * Disable E2EE location sharing with a friend
   */
  async function disableE2eeSharing(friendHandle: string) {
    await api.delete(
      `/location/e2ee/config/${encodeURIComponent(friendHandle)}`,
    )
  }

  /**
   * Get encrypted locations from friends
   */
  async function getFriendLocations() {
    const { data } = await api.get('/location/e2ee/friends')
    return data.locations as Array<{
      id: string
      fromUserId: string
      senderHandle: string
      encryptedLocation: string
      nonce: string
      updatedAt: string
    }>
  }

  /**
   * Ask a friend's primary device for a fresh fix. Over the per-viewer limit
   * the server answers 429, which reads as `throttled`.
   */
  async function requestLocation(
    friendHandle: string,
    reason: RequestReason,
  ): Promise<RequestAnswer> {
    try {
      const { data } = await api.post<RequestAnswer>(
        '/location/e2ee/request',
        { friendHandle, reason },
        { silent: true },
      )
      return data
    } catch (error) {
      if (isAxiosError(error) && error.response?.status === 429) {
        const now = new Date().toISOString()
        return { status: 'throttled', requestedAt: now, expiresAt: now }
      }
      throw error
    }
  }

  async function getSharingSettings(): Promise<{ notifyOnLook: boolean }> {
    const { data } = await api.get('/location/e2ee/settings')
    return data
  }

  async function setNotifyOnLook(notifyOnLook: boolean): Promise<{ notifyOnLook: boolean }> {
    const { data } = await api.put('/location/e2ee/settings', { notifyOnLook })
    return data
  }

  return {
    // Configuration
    getE2eeConfigs,
    setE2eeConfig,
    disableE2eeSharing,

    // Location Updates
    getFriendLocations,
    requestLocation,

    // Settings
    getSharingSettings,
    setNotifyOnLook,
  }
}

export const useLocationService = createSharedComposable(locationService)
