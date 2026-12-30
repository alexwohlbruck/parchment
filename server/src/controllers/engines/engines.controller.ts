import { Elysia } from 'elysia'
import { hasPermission } from '../../lib/auth/permissions'
import { getPermissions } from '../../services/auth/permissions.service'
import { readPass, resselModule, resselModuleFile } from '../../services/engines/ressel-module.service'
import { PermissionId } from '../../types/auth.types'

const notFound = { message: 'Not found' }

/** The public web build, when installed on this server. */
const address = new Elysia({ prefix: '/engines' })
  .get(
    '/ressel',
    async ({ set, status }) => {
      set.headers['cache-control'] = 'no-store'
      return (await resselModule()) ?? status(404, notFound)
    },
    { detail: { hide: true } },
  )

/** Existing signed addresses still require their original account permission. */
const files = new Elysia({ prefix: '/engines' }).get(
  '/ressel/:pass/:build/*',
  async ({ params, status }) => {
    const published = params.pass === 'public'
    const userId = published ? null : readPass(params.pass)
    if (!published && (!userId || !hasPermission(await getPermissions(userId), PermissionId.MAP_RESSEL_ENGINE))) {
      return status(403, { message: 'Forbidden' })
    }
    const file = await resselModuleFile(params.build, params['*'], published)
    if (!file) return status(404, notFound)
    return new Response(file.body, {
      headers: {
        'Content-Type': file.type,
        'Cache-Control': `${published ? 'public' : 'private'}, max-age=604800, immutable`,
        'X-Content-Type-Options': 'nosniff',
      },
    })
  },
  { detail: { hide: true } },
)

export default new Elysia().use(files).use(address)
