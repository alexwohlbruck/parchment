import { createHash } from 'node:crypto'
import { deriveAllKeys, exportPublicKey } from '../../../web/src/lib/identity/key-derivation'
import { buildRelationshipId, encryptLocationForFriendV2 } from '../../../web/src/lib/identity/friend-encryption'
import { encryptDeviceInfo, encryptDeviceLocation } from '../../../web/src/lib/identity/device-encryption'
import type { LocationData } from '../../../web/src/lib/friends/location-data'
import type { FriendListEntry } from '../../../server/src/services/friends/friendships.service'
import type { FriendInvitation } from '../../../server/src/schema/friend-invitations.schema'
import type { LocationSharingConfig } from '../../../server/src/schema/location.schema'
import type { DeviceList } from '../../../server/src/types/devices.types'
import type { UserVehicleDto } from '../../../server/src/types/vehicle.types'
import type { Serialized } from '../../../server/src/types/wire.types'
import { DOMAIN, HANDLE, USER } from '../account'
import { encryptionKey as myEncryptionKey, fixtureSeed } from '../identity'
import { daysAgo, minutesAgo } from './time'

interface Friend {
  handle: string
  name: string
  location: { lat: number; lng: number; minutesAgo: number; battery: number; speed?: number; heading?: number }
  locationOnRequest?: boolean
}

/** The apps' `FriendsFixture` people, in Charlotte. */
export const FRIENDS: Friend[] = [
  { handle: `maya@${DOMAIN}`, name: 'Maya Chen', location: { lat: 35.2206, lng: -80.8128, minutesAgo: 1.5, battery: 0.72, speed: 1.4, heading: 92 } },
  { handle: 'jonah@trailhead.social', name: 'Jonah Reyes', location: { lat: 35.2468, lng: -80.8053, minutesAgo: 42, battery: 0.18 } },
  { handle: `priya@${DOMAIN}`, name: 'Priya Patel', location: { lat: 35.2272, lng: -80.8436, minutesAgo: 0.3, battery: 0.64, speed: 0 }, locationOnRequest: true },
]

export const keysOf = (handle: string) => deriveAllKeys(new Uint8Array(createHash('sha256').update(`native-test-server:${handle}`).digest()))

export function friends(): Serialized<FriendListEntry>[] {
  return FRIENDS.map((friend, i) => {
    const keys = keysOf(friend.handle)
    return {
      id: `f${i + 1}`,
      userId: USER.id,
      friendHandle: friend.handle,
      friendSigningKey: exportPublicKey(keys.signing.publicKey),
      friendEncryptionKey: exportPublicKey(keys.encryption.publicKey),
      friendName: friend.name,
      friendPicture: null,
      status: 'accepted',
      establishedAt: daysAgo(120 - i * 30),
      revokedAt: null,
      createdAt: daysAgo(120 - i * 30),
      locationOnRequest: friend.locationOnRequest ?? false,
    }
  })
}

export function invitations(direction: string | null): Serialized<FriendInvitation>[] {
  const all: Serialized<FriendInvitation>[] = [
    { id: 'i1', fromHandle: `sam_okafor@${DOMAIN}`, toHandle: HANDLE, localUserId: USER.id, direction: 'incoming', status: 'pending', originServer: DOMAIN, signature: null, createdAt: daysAgo(1), expiresAt: daysAgo(-13) },
    { id: 'i2', fromHandle: HANDLE, toHandle: 'lee@northwind.example', localUserId: USER.id, direction: 'outgoing', status: 'pending', originServer: DOMAIN, signature: null, createdAt: daysAgo(3), expiresAt: daysAgo(-11) },
  ]
  return direction ? all.filter((invitation) => invitation.direction === direction) : all
}

/** Each sharing friend's latest position, sealed to this account as they would send it. */
export async function friendLocations() {
  const myKey = Uint8Array.from(Buffer.from(myEncryptionKey, 'base64'))
  return {
    locations: await Promise.all(
      FRIENDS.filter((friend) => !friend.locationOnRequest).map(async (friend, i) => {
        const sentAt = minutesAgo(friend.location.minutesAgo)
        const { minutesAgo: _, ...position } = friend.location
        const location: LocationData = { ...position, accuracy: 10, timestamp: Date.parse(sentAt) }
        return {
          id: `loc-${i + 1}`,
          fromUserId: `user-${i + 1}`,
          senderHandle: friend.handle,
          encryptedLocation: await encryptLocationForFriendV2({
            location,
            mySigningPrivateKey: keysOf(friend.handle).signing.privateKey,
            friendEncryptionPublicKey: myKey,
            binding: { senderId: friend.handle, recipientId: HANDLE, relationshipId: buildRelationshipId(friend.handle, HANDLE), timestamp: sentAt },
          }),
          nonce: sentAt,
          updatedAt: sentAt,
        }
      }),
    ),
  }
}

/** Shares the app started or stopped this run, by friend handle; null is stopped. */
const shareChanges = new Map<string, Serialized<LocationSharingConfig> | null>()

export function sharingConfigs(): Serialized<LocationSharingConfig>[] {
  const fixtures: Serialized<LocationSharingConfig>[] = [
    { id: 'cfg-1', userId: USER.id, friendHandle: FRIENDS[0].handle, enabled: true, expiresAt: minutesAgo(-60), createdAt: daysAgo(1), updatedAt: daysAgo(1) },
    { id: 'cfg-2', userId: USER.id, friendHandle: FRIENDS[1].handle, enabled: true, expiresAt: null, createdAt: daysAgo(30), updatedAt: daysAgo(30) },
  ]
  const changed = [...shareChanges.values()].filter((config) => config !== null)
  return [...fixtures.filter((config) => !shareChanges.has(config.friendHandle)), ...changed]
}

export function startSharing(friendHandle: string, expiresAt: string | null): Serialized<LocationSharingConfig> {
  const now = new Date().toISOString()
  const config = { id: `cfg-${friendHandle}`, userId: USER.id, friendHandle, enabled: true, expiresAt, createdAt: now, updatedAt: now }
  shareChanges.set(friendHandle, config)
  return config
}

export function stopSharing(friendHandle: string): boolean {
  const deleted = sharingConfigs().some((config) => config.friendHandle === friendHandle)
  shareChanges.set(friendHandle, null)
  return deleted
}

let notifyOnLook = true
export const sharingSettings = () => ({ notifyOnLook })
export function setNotifyOnLook(on: boolean) {
  notifyOnLook = on
  return { notifyOnLook }
}

/** The device the app registered last, listed as this one. */
let currentDeviceId = 'd0000000-0000-4000-8000-000000000001'
export const registerDevice = (id: unknown) => {
  if (typeof id === 'string' && id) currentDeviceId = id
}

interface DeviceFixture {
  id: string
  platform: 'ios' | 'android'
  formFactor: 'phone' | 'tablet'
  osVersion: string
  name: string
  model: string
  at: [number, number]
  minutesAgo: number
  battery: number
}

export function devices(): Serialized<DeviceList> {
  const list: DeviceFixture[] = [
    { id: currentDeviceId, platform: 'ios', formFactor: 'phone', osVersion: '26.2', name: 'iPhone 17 Pro', model: 'iPhone 17 Pro', at: [35.2516, -80.8079], minutesAgo: 0.7, battery: 0.82 },
    { id: 'fixture-ipad', platform: 'ios', formFactor: 'tablet', osVersion: '26.2', name: 'iPad Air 11-inch', model: 'iPad Air 11-inch', at: [35.2296, -80.8410], minutesAgo: 3, battery: 0.46 },
    { id: 'fixture-pixel', platform: 'android', formFactor: 'phone', osVersion: '16', name: "Ferdinand's Pixel", model: 'Google Pixel 9', at: [35.2440, -80.8180], minutesAgo: 6, battery: 0.58 },
    { id: 'fixture-tablet', platform: 'android', formFactor: 'tablet', osVersion: '16', name: 'Galaxy Tab', model: 'Samsung SM-X710', at: [35.2190, -80.8600], minutesAgo: 300, battery: 0.12 },
  ]
  return {
    devices: list.map((d) => {
      const updated = minutesAgo(d.minutesAgo)
      const record = { seed: fixtureSeed, userId: USER.id, deviceId: d.id }
      const location: LocationData = { lat: d.at[0], lng: d.at[1], accuracy: 12, battery: d.battery, timestamp: Date.parse(updated) }
      return {
        id: d.id,
        platform: d.platform,
        formFactor: d.formFactor,
        appVersion: '0.1.0',
        osVersion: d.osVersion,
        encryptedInfo: encryptDeviceInfo({ ...record, info: { name: d.name, model: d.model } }),
        encryptedLocation: encryptDeviceLocation({ ...record, location, nonce: updated }),
        locationNonce: updated,
        locationUpdatedAt: updated,
        isPrimary: d.id === currentDeviceId,
        lastSeenAt: updated,
        isCurrent: d.id === currentDeviceId,
      }
    }),
    primaryDeviceId: currentDeviceId,
    push: { ios: true, android: true },
  }
}

export function vehicles(): UserVehicleDto[] {
  return [
    { id: 'v1', type: 'car', energyType: 'electric', name: 'Model 3', isActive: true, lastKnownLocation: { lat: 35.2511, lng: -80.8071 }, locationSource: 'manual', locationUpdatedAt: minutesAgo(180), createdAt: daysAgo(200), updatedAt: minutesAgo(180) },
    { id: 'v2', type: 'bike', energyType: null, name: 'Commuter bike', isActive: false, lastKnownLocation: null, locationSource: 'manual', locationUpdatedAt: null, createdAt: daysAgo(90), updatedAt: daysAgo(90) },
  ]
}
