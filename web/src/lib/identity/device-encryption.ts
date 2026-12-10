import { hkdf } from '@noble/hashes/hkdf.js'
import { sha256 } from '@noble/hashes/sha2.js'
import { decryptEnvelopeString, encryptEnvelopeString, type AAD } from './crypto-envelope'
import type { LocationData } from '@/lib/friends/location-data'

export const DEVICE_KEY_CONTEXT = 'parchment-devices-v1'

/** A device's name and model, sealed so only the user's own devices can read them. */
export interface DeviceInfo {
  name: string
  model: string
}

export function deriveDeviceKey(seed: Uint8Array): Uint8Array {
  return hkdf(sha256, seed, undefined, new TextEncoder().encode(DEVICE_KEY_CONTEXT), 32)
}

interface DeviceRecord {
  seed: Uint8Array
  userId: string
  deviceId: string
}

const infoAad = ({ userId, deviceId }: DeviceRecord): AAD => ({
  userId,
  recordType: 'device-info',
  recordId: deviceId,
  keyContext: DEVICE_KEY_CONTEXT,
})

// Binding the report's nonce stops a captured report being replayed as a later one.
const locationAad = ({ userId, deviceId }: DeviceRecord, nonce: string): AAD => ({
  userId,
  recordType: 'device-location',
  recordId: deviceId,
  keyContext: `${DEVICE_KEY_CONTEXT}|ts=${nonce}`,
})

export function encryptDeviceInfo(params: DeviceRecord & { info: DeviceInfo }): string {
  return encryptEnvelopeString({
    plaintext: JSON.stringify({ name: params.info.name, model: params.info.model }),
    key: deriveDeviceKey(params.seed),
    aad: infoAad(params),
  })
}

export function decryptDeviceInfo(params: DeviceRecord & { envelope: string }): DeviceInfo {
  return JSON.parse(
    decryptEnvelopeString({
      envelope: params.envelope,
      key: deriveDeviceKey(params.seed),
      aad: infoAad(params),
    }),
  ) as DeviceInfo
}

export function encryptDeviceLocation(
  params: DeviceRecord & { location: LocationData; nonce: string },
): string {
  return encryptEnvelopeString({
    plaintext: JSON.stringify(params.location),
    key: deriveDeviceKey(params.seed),
    aad: locationAad(params, params.nonce),
  })
}

export function decryptDeviceLocation(
  params: DeviceRecord & { envelope: string; nonce: string },
): LocationData {
  return JSON.parse(
    decryptEnvelopeString({
      envelope: params.envelope,
      key: deriveDeviceKey(params.seed),
      aad: locationAad(params, params.nonce),
    }),
  ) as LocationData
}
