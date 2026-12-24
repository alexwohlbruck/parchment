import { Elysia } from 'elysia'
import { permissions } from '../../middleware/auth.middleware'
import { hasPermission } from '../../lib/auth/permissions'
import { getPermissions } from '../../services/auth/permissions.service'
import { readPass, resselModuleFile, resselModulePath } from '../../services/engines/ressel-module.service'
import { PermissionId } from '../../types/auth.types'

const notFound = { message: 'Not found' }

/** Where the experimental engine's module is, for the accounts that may use it. */
const address = new Elysia({ prefix: '/engines' })
  .use(permissions(PermissionId.MAP_RESSEL_ENGINE))
  .get(
    '/ressel',
    async ({ user, set, status }) => {
      set.headers['cache-control'] = 'no-store'
      const path = await resselModulePath(user.id)
      return path ? { path } : status(404, notFound)
    },
    { detail: { hide: true } },
  )

/**
 * The module's files. Its scripts import each other by relative address, which
 * carries no session, so the address itself holds a signed pass. The account's
 * permission is looked up again for every file.
 */
const files = new Elysia({ prefix: '/engines' }).get(
  '/ressel/:pass/:build/*',
  async ({ params, status }) => {
    const userId = readPass(params.pass)
    if (!userId || !hasPermission(await getPermissions(userId), PermissionId.MAP_RESSEL_ENGINE)) {
      return status(403, { message: 'Forbidden' })
    }
    const file = await resselModuleFile(params.build, params['*'])
    if (!file) return status(404, notFound)
    return new Response(file.body, {
      headers: {
        'Content-Type': file.type,
        'Cache-Control': 'private, max-age=604800, immutable',
        'X-Content-Type-Options': 'nosniff',
      },
    })
  },
  { detail: { hide: true } },
)

export default new Elysia().use(files).use(address)
