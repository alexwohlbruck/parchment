import { get, post, type Route } from '../router'
import { devices, friendLocations, friends, invitations, registerDevice, sharingConfigs, vehicles } from '../fixtures/social'

export const routes: Route[] = [
  get('/friends', () => ({ friends: friends() })),
  get('/friends/invitations', ({ query }) => ({ invitations: invitations(query.get('direction')) })),
  get('/location/e2ee/config', () => ({ configs: sharingConfigs() })),
  get('/location/e2ee/friends', friendLocations),
  get('/location/e2ee/settings', () => ({ notifyOnLook: true })),
  get('/devices', devices),
  post('/devices', ({ body }) => {
    registerDevice(body?.deviceId)
    const list = devices()
    return { device: list.devices[0], primaryDeviceId: list.primaryDeviceId }
  }),
  get('/vehicles', () => ({ vehicles: vehicles() })),
]
