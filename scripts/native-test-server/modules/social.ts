import { del, get, post, put, type Route } from '../router'
import {
  devices,
  friendLocations,
  friends,
  invitations,
  registerDevice,
  setNotifyOnLook,
  sharingConfigs,
  sharingSettings,
  startSharing,
  stopSharing,
  vehicles,
} from '../fixtures/social'

export const routes: Route[] = [
  get('/friends', () => ({ friends: friends() })),
  get('/friends/invitations', ({ query }) => ({ invitations: invitations(query.get('direction')) })),
  get('/location/e2ee/config', () => ({ configs: sharingConfigs() })),
  get('/location/e2ee/friends', friendLocations),
  post('/location/e2ee/config', ({ body }) => ({ config: startSharing(body.friendHandle, body.expiresAt ?? null) })),
  del('/location/e2ee/config/:friendHandle', ({ params }) => ({ deleted: stopSharing(params.friendHandle) })),
  get('/location/e2ee/settings', sharingSettings),
  put('/location/e2ee/settings', ({ body }) => setNotifyOnLook(body?.notifyOnLook === true)),
  get('/devices', devices),
  post('/devices', ({ body }) => {
    registerDevice(body?.deviceId)
    const list = devices()
    return { device: list.devices[0], primaryDeviceId: list.primaryDeviceId }
  }),
  get('/vehicles', () => ({ vehicles: vehicles() })),
]
