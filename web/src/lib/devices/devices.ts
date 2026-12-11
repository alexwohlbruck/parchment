import type { DeviceWire } from '@/types/devices.types'
import type { DeviceInfo } from '@/lib/identity/device-encryption'
import type { LocationData } from '@/lib/friends/location-data'
import { isValidLocationData } from '@/lib/friends/friend-location'

/** A device's report counts as fresh for 10 min. */
export const DEVICE_FRESH_MS = 10 * 60_000
/** A primary silent this long gets the "hasn't updated in a day" notice. */
export const PRIMARY_QUIET_MS = 24 * 60 * 60_000

export interface DeviceView {
  id: string
  platform: DeviceWire['platform']
  formFactor: DeviceWire['formFactor']
  appVersion: string | null
  osVersion: string | null
  isPrimary: boolean
  isCurrent: boolean
  lastSeenAt: Date | null
  info: DeviceInfo | null
  location: LocationData | null
  locationUpdatedAt: Date | null
}

export interface DeviceSealOpener {
  info(device: DeviceWire): DeviceInfo
  location(device: DeviceWire): LocationData
}

/** Open what the server holds sealed; anything that won't open reads as "No location yet". */
export function openDevice(wire: DeviceWire, open: DeviceSealOpener): DeviceView {
  let info: DeviceInfo | null = null
  let location: LocationData | null = null
  try {
    if (wire.encryptedInfo) info = open.info(wire)
  } catch {
    info = null
  }
  try {
    if (wire.encryptedLocation && wire.locationNonce) {
      const opened = open.location(wire)
      location = isValidLocationData(opened) ? opened : null
    }
  } catch {
    location = null
  }
  return {
    id: wire.id,
    platform: wire.platform,
    formFactor: wire.formFactor,
    appVersion: wire.appVersion,
    osVersion: wire.osVersion,
    isPrimary: wire.isPrimary,
    isCurrent: wire.isCurrent,
    lastSeenAt: wire.lastSeenAt ? new Date(wire.lastSeenAt) : null,
    info,
    location,
    locationUpdatedAt: location && wire.locationUpdatedAt ? new Date(wire.locationUpdatedAt) : null,
  }
}

/** This device first, then the primary, then the most recently seen. */
export function sortDevices(devices: DeviceView[]): DeviceView[] {
  const rank = (d: DeviceView) => (d.isCurrent ? 0 : d.isPrimary ? 1 : 2)
  return [...devices].sort(
    (a, b) =>
      rank(a) - rank(b) ||
      (b.lastSeenAt?.getTime() ?? 0) - (a.lastSeenAt?.getTime() ?? 0),
  )
}

export function isReportFresh(updatedAt: Date, now: number): boolean {
  return now - updatedAt.getTime() < DEVICE_FRESH_MS
}

export function isDeviceFresh(device: DeviceView, now: number): boolean {
  return !!device.locationUpdatedAt && isReportFresh(device.locationUpdatedAt, now)
}

export function isPrimaryQuiet(primary: DeviceView, now: number): boolean {
  return !primary.lastSeenAt || now - primary.lastSeenAt.getTime() >= PRIMARY_QUIET_MS
}

/** The `friends.devices.kind.*` key naming this kind of device. */
export function deviceKindKey(device: Pick<DeviceView, 'platform' | 'formFactor'>): string {
  if (device.platform === 'ios') return device.formFactor === 'tablet' ? 'ipad' : 'iphone'
  return device.formFactor
}

export interface DeviceMarker {
  id: string
  lng: number
  lat: number
  formFactor: DeviceWire['formFactor']
  /** The device's own name, or null when only its kind can name it. */
  name: string | null
  updatedAt: Date
}

export interface DeviceMarkerScope {
  /** The Friends layer is on, or the Devices tab is open. */
  showAll: boolean
  /** A device whose page is open is drawn even when nothing else is. */
  openDeviceId?: string | null
}

/** The user's other devices with a location, as map markers; the device in hand is the location puck. */
export function deviceMarkers(devices: DeviceView[], scope: DeviceMarkerScope): DeviceMarker[] {
  return devices
    .filter((d) => !d.isCurrent && d.location && d.locationUpdatedAt)
    .filter((d) => scope.showAll || d.id === scope.openDeviceId)
    .map((d) => ({
      id: d.id,
      lng: d.location!.lng,
      lat: d.location!.lat,
      formFactor: d.formFactor,
      name: d.info?.name || null,
      updatedAt: d.locationUpdatedAt!,
    }))
}
