/**
 * Unit tests for useE2eeLocationBroadcast composable
 *
 * Tests cover:
 * - Starting and stopping broadcasts
 * - Encrypting location for multiple friends
 * - Geolocation handling
 * - Error handling
 */

import { describe, test, expect, beforeEach, vi, afterEach } from 'vitest'
import { ref, computed, nextTick } from 'vue'
import {
  generateSeed,
  deriveAllKeys,
  exportPublicKey,
} from '@/lib/identity/federation-crypto'

// Mock the stores and services
const mockFriends = ref<any[]>([])
const mockEncryptionPrivateKey = ref<Uint8Array | null>(null)
const mockSigningPrivateKey = ref<Uint8Array | null>(null)
const mockHandle = ref<string | null>(null)
const mockIsSetupComplete = ref(false)

vi.mock('@/stores/identity/identity.store', () => ({
  useIdentityStore: () => ({
    encryptionPrivateKey: mockEncryptionPrivateKey,
    signingPrivateKey: mockSigningPrivateKey,
    handle: mockHandle,
    isSetupComplete: mockIsSetupComplete,
  }),
}))

const mockLoadAllFriends = vi.fn()

vi.mock('@/stores/friends/friends.store', () => ({
  useFriendsStore: () => ({
    friends: mockFriends,
    loadAll: mockLoadAllFriends,
  }),
}))

vi.mock('@/stores/friends/friend-key-pins.store', () => ({
  useFriendKeyPinsStore: () => ({
    trustedKeys: async (friend: any) => ({
      signingKey: friend.friendSigningKey,
      encryptionKey: friend.friendEncryptionKey,
    }),
  }),
}))

const mockGetE2eeConfigs = vi.fn()
const mockUpdateLocation = vi.fn()

vi.mock('@/services/friends/location-share.service', () => ({
  useLocationService: () => ({
    getE2eeConfigs: mockGetE2eeConfigs,
    updateLocation: mockUpdateLocation,
  }),
}))

// Mock geolocation service
const mockCoords = ref({
  latitude: Infinity,
  longitude: Infinity,
  accuracy: 0,
  altitude: null as number | null,
  altitudeAccuracy: null as number | null,
  heading: null as number | null,
  speed: null as number | null,
})
const mockGeoError = ref<GeolocationPositionError | null>(null)
const mockIsSupported = ref(true)
const mockResume = vi.fn()
const mockPause = vi.fn()

vi.mock('@/services/device/geolocation.service', () => ({
  useGeolocationService: () => ({
    coords: mockCoords,
    locatedAt: ref<number | null>(null),
    error: mockGeoError,
    isSupported: mockIsSupported,
    resume: mockResume,
    pause: mockPause,
    keepInBackground: () => () => {},
    permissionState: ref('granted'),
    hasLocation: computed(() => mockCoords.value.latitude !== Infinity),
    lngLat: computed(() =>
      mockCoords.value.latitude !== Infinity
        ? { lng: mockCoords.value.longitude, lat: mockCoords.value.latitude }
        : null,
    ),
    accuracy: computed(() =>
      mockCoords.value.latitude !== Infinity ? mockCoords.value.accuracy : null,
    ),
    heading: computed(() => mockCoords.value.heading),
  }),
}))

vi.mock('@vueuse/core', () => ({
  createSharedComposable: (fn: () => any) => fn,
}))

// Import after mocks
import { useE2eeLocationBroadcast } from './useE2eeLocationBroadcast'

describe('useE2eeLocationBroadcast', () => {
  let aliceKeys: ReturnType<typeof deriveAllKeys>
  let bobKeys: ReturnType<typeof deriveAllKeys>
  let charlieKeys: ReturnType<typeof deriveAllKeys>

  beforeEach(() => {
    // Generate test keys
    aliceKeys = deriveAllKeys(generateSeed())
    bobKeys = deriveAllKeys(generateSeed())
    charlieKeys = deriveAllKeys(generateSeed())

    // Reset mocks
    vi.clearAllMocks()
    mockFriends.value = []
    mockEncryptionPrivateKey.value = null
    mockSigningPrivateKey.value = null
    mockHandle.value = null
    mockIsSetupComplete.value = false

    mockGetE2eeConfigs.mockResolvedValue([])
    mockUpdateLocation.mockResolvedValue({ success: true })

    // Reset geolocation mock state
    mockIsSupported.value = true
    mockGeoError.value = null
    mockCoords.value = {
      latitude: Infinity,
      longitude: Infinity,
      accuracy: 0,
      altitude: null,
      altitudeAccuracy: null,
      heading: null,
      speed: null,
    }
    // When resume is called, simulate getting a position
    mockResume.mockImplementation(() => {
      mockCoords.value = {
        latitude: 37.7749,
        longitude: -122.4194,
        accuracy: 10,
        altitude: 15,
        altitudeAccuracy: null,
        heading: 180,
        speed: 5,
      }
    })
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  describe('Initial State', () => {
    test('starts disabled', () => {
      const { isEnabled, isBroadcasting } = useE2eeLocationBroadcast()

      expect(isEnabled.value).toBe(false)
      expect(isBroadcasting.value).toBe(false)
    })

    test('has no initial error', () => {
      const { broadcastError } = useE2eeLocationBroadcast()

      expect(broadcastError.value).toBeNull()
    })
  })

  describe('start', () => {
    test('fails when identity not set up', async () => {
      mockIsSetupComplete.value = false

      const { start, broadcastError, isEnabled } = useE2eeLocationBroadcast()
      await start()

      expect(broadcastError.value).toBe('Identity not set up')
      expect(isEnabled.value).toBe(false)
    })

    test('loads friends with sharing enabled', async () => {
      mockIsSetupComplete.value = true
      mockEncryptionPrivateKey.value = aliceKeys.encryption.privateKey

      mockGetE2eeConfigs.mockResolvedValue([
        { friendHandle: 'bob@server', enabled: true },
        { friendHandle: 'charlie@server', enabled: false }, // Not enabled
      ])

      mockFriends.value = [
        {
          friendHandle: 'bob@server',
          friendEncryptionKey: exportPublicKey(bobKeys.encryption.publicKey),
          friendSigningKey: exportPublicKey(bobKeys.signing.publicKey),
        },
        {
          friendHandle: 'charlie@server',
          friendEncryptionKey: exportPublicKey(charlieKeys.encryption.publicKey),
          friendSigningKey: exportPublicKey(charlieKeys.signing.publicKey),
        },
      ]

      const { activate, friendsWithSharing } = useE2eeLocationBroadcast()
      await activate()

      // Only Bob should be in the sharing list
      expect(friendsWithSharing.value).toHaveLength(1)
      expect(friendsWithSharing.value[0].friendHandle).toBe('bob@server')
    })

    test('starts geolocation watching', async () => {
      vi.useFakeTimers()
      mockIsSetupComplete.value = true
      mockEncryptionPrivateKey.value = aliceKeys.encryption.privateKey
      mockGetE2eeConfigs.mockResolvedValue([])

      const { start, isEnabled } = useE2eeLocationBroadcast()
      await start()

      expect(mockResume).toHaveBeenCalled()
      expect(isEnabled.value).toBe(true)

      vi.useRealTimers()
    })
  })

  describe('stop', () => {
    test('stops geolocation watching', async () => {
      vi.useFakeTimers()
      mockIsSetupComplete.value = true
      mockEncryptionPrivateKey.value = aliceKeys.encryption.privateKey

      const { start, stop, isEnabled } = useE2eeLocationBroadcast()
      await start()
      expect(isEnabled.value).toBe(true)

      stop()
      expect(isEnabled.value).toBe(false)

      vi.useRealTimers()
    })
  })

  describe('lifecycle', () => {
    test('a stop() during start() leaves broadcasting off', async () => {
      mockIsSetupComplete.value = true
      let release!: (v: unknown[]) => void
      mockGetE2eeConfigs.mockReturnValue(new Promise((r) => (release = r)))

      const { start, stop, isEnabled } = useE2eeLocationBroadcast()
      const starting = start()
      stop()
      release([])
      await starting

      expect(isEnabled.value).toBe(false)
    })

    test('starts once sharing is on, and stops when deactivated', async () => {
      mockIsSetupComplete.value = true
      mockGetE2eeConfigs.mockResolvedValue([{ friendHandle: 'bob@server', enabled: true }])

      const { activate, deactivate, isEnabled } = useE2eeLocationBroadcast()
      await activate()
      await vi.waitFor(() => expect(isEnabled.value).toBe(true))

      deactivate()
      expect(isEnabled.value).toBe(false)
    })
  })

  describe('loadFriendsWithSharing', () => {
    test('filters out friends without encryption key', async () => {
      mockGetE2eeConfigs.mockResolvedValue([
        { friendHandle: 'bob@server', enabled: true },
        { friendHandle: 'nokey@server', enabled: true },
      ])

      mockFriends.value = [
        {
          friendHandle: 'bob@server',
          friendEncryptionKey: exportPublicKey(bobKeys.encryption.publicKey),
          friendSigningKey: exportPublicKey(bobKeys.signing.publicKey),
        },
        {
          friendHandle: 'nokey@server',
          friendEncryptionKey: null, // No key
        },
      ]

      const { activate, friendsWithSharing } = useE2eeLocationBroadcast()
      await activate()

      expect(friendsWithSharing.value).toHaveLength(1)
      expect(friendsWithSharing.value[0].friendHandle).toBe('bob@server')
    })

    test('returns empty array when no friends have sharing enabled', async () => {
      mockGetE2eeConfigs.mockResolvedValue([])

      const { activate, friendsWithSharing } = useE2eeLocationBroadcast()
      await activate()

      expect(friendsWithSharing.value).toEqual([])
    })
  })

  // Encryption integration tests for broadcast live in
  // federation-crypto-ecies.test.ts, which covers the v2 ECIES path that
  // actually ships.

  describe('Geolocation Errors', () => {
    test('handles geolocation not supported', async () => {
      mockIsSupported.value = false

      mockIsSetupComplete.value = true
      mockEncryptionPrivateKey.value = aliceKeys.encryption.privateKey

      const { start, broadcastError } = useE2eeLocationBroadcast()
      await start()

      expect(broadcastError.value).toBe('Geolocation not supported')

      // Restore
      mockIsSupported.value = true
    })

    test('handles geolocation permission denied', async () => {
      mockResume.mockImplementation(() => {
        mockGeoError.value = { code: 1, message: 'Permission denied' } as GeolocationPositionError
      })

      mockIsSetupComplete.value = true
      mockEncryptionPrivateKey.value = aliceKeys.encryption.privateKey

      const { start, broadcastError } = useE2eeLocationBroadcast()
      await start()

      // Wait for error to propagate
      await nextTick()
      await nextTick()

      // Composable starts but coords remain at Infinity so no broadcast occurs
      // broadcastError is not set for geolocation errors (only for 'not supported' or broadcast failures)
      expect(mockResume).toHaveBeenCalled()
    })
  })

})

// Location data format is a pure shape type now (no v1 encrypt/decrypt
// behavior to exercise). Keeping a single round-trip assertion would
// duplicate the v2 ECIES tests in federation-crypto-ecies.test.ts, so
// this describe block was removed rather than ported.

