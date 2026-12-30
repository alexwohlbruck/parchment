import type { Route } from './router'
import { routes as ask } from './modules/ask'
import { routes as auth } from './modules/auth'
import { routes as library } from './modules/library'
import { routes as moderation } from './modules/moderation'
import { routes as offline } from './modules/offline'
import { routes as photorealistic } from './modules/photorealistic'
import { routes as places } from './modules/places'
import { routes as social } from './modules/social'
import { routes as streetView } from './modules/street-view'
import { routes as system } from './modules/system'

export const routes: Route[] = [...auth, ...library, ...social, ...places, ...ask, ...system, ...photorealistic, ...streetView, ...moderation, ...offline]
