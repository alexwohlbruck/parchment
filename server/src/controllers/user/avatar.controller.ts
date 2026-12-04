import Elysia, { t } from 'elysia'
import { requireAuth } from '../../middleware/auth.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { removeAvatar, setAvatar } from '../../services/user/avatar.service'
import { UnreadableImageError } from '../../lib/image/webp'
import { sniffImageType, type RasterImageType } from '../../lib/image/image-type'
import { NO_CONTENT } from '../../types/api-response.types'

const MAX_SIZE = 2 * 1024 * 1024
const ALLOWED_TYPES: RasterImageType[] = ['image/jpeg', 'image/png', 'image/webp']

const app = new Elysia({ prefix: '/users' })

app.use(i18nPlugin).use(requireAuth).post(
  '/me/avatar',
  async ({ body: { file }, user, set, t }) => {
    if (file.size > MAX_SIZE) {
      set.status = 400
      return { message: t('errors.avatar.tooLarge') }
    }

    const bytes = new Uint8Array(await file.arrayBuffer())
    const type = sniffImageType(bytes)
    if (!type || !ALLOWED_TYPES.includes(type)) {
      set.status = 400
      return { message: t('errors.avatar.invalidType') }
    }

    try {
      return { picture: await setAvatar(user.id, bytes) }
    } catch (error) {
      if (!(error instanceof UnreadableImageError)) throw error
      set.status = 400
      return { message: t('errors.avatar.invalidType') }
    }
  },
  {
    body: t.Object({
      file: t.File(),
    }),
    response: {
      200: t.Object({ picture: t.String({ description: 'Absolute URL of the new avatar' }) }),
      400: t.Object({ message: t.String() }),
    },
    detail: {
      tags: ['Users'],
      summary: 'Upload avatar',
      description:
        'Accepts a JPEG, PNG or WebP up to 2MB (judged by its contents, not its name), center-crops it to a 256px square WebP and sets it as the caller’s picture. Each upload gets a new URL, so it can be cached indefinitely.',
    },
  },
)

app.use(requireAuth).delete(
  '/me/avatar',
  async ({ user, set }) => {
    await removeAvatar(user.id)
    set.status = 204
  },
  {
    detail: {
      tags: ['Users'],
      summary: 'Delete avatar',
      responses: { 204: NO_CONTENT },
    },
  },
)

export default app
