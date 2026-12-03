import { Elysia } from 'elysia'
import bookmarks from './bookmarks.controller'
import canvases from './canvases.controller'
import collections from './collections.controller'
import importer from './import.controller'
import layers from './layers.controller'
import routes from './routes.controller'
import trips from './saved-trips.controller'

const app = new Elysia({ prefix: '/library' })
  .use(bookmarks)
  .use(canvases)
  .use(collections)
  .use(importer)
  .use(layers)
  .use(routes)
  .use(trips)

export default app
