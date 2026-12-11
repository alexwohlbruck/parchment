import { Elysia, t } from 'elysia'

import { i18nPlugin } from '../../middleware/i18n.middleware'
import { makeIpRateLimit } from '../../middleware/rate-limit.middleware'
import { cardMeta } from '../../lib/links/link-preview'
import { linkCard } from '../../services/link-preview/link-preview.service'
import { ErrorResponseSchema } from '../../types/api-response.types'

const linkPreviewResponse = t.Object({
  title: t.String(),
  description: t.String(),
  url: t.String(),
  image: t.String(),
  meta: t.String({ description: 'The same card as escaped `<head>` tags: title, description, Open Graph and Twitter' }),
})

function webLink(value: string): URL | null {
  try {
    const url = new URL(value)
    return url.protocol === 'https:' || url.protocol === 'http:' ? url : null
  } catch {
    return null
  }
}

const linkPreviewController = new Elysia({ prefix: '/link-preview' })
  .use(i18nPlugin)
  .use(makeIpRateLimit({ name: 'link-preview', limit: 600, windowMs: 60_000 }))
  .get(
    '/',
    async ({ query, set, t, language }) => {
      const url = webLink(query.url)
      if (!url) {
        set.status = 400
        return { message: t('errors.validation.invalid', { field: 'url' }) }
      }
      const card = await linkCard(url, t, language)
      set.headers['cache-control'] = 'public, max-age=300'
      return { ...card, meta: cardMeta(card) }
    },
    {
      query: t.Object({
        url: t.String({ description: 'The shared link, on the web app’s origin' }),
      }),
      response: { 200: linkPreviewResponse, 400: ErrorResponseSchema },
      detail: {
        tags: ['Public'],
        summary: 'Link preview card for a shared web link',
        description:
          'The Open Graph and Twitter card for a place, directions, public route, canvas or collection link, read by the web host when a link-preview crawler asks for the page. Private or unknown items get a generic card that names nothing. Answers in the `Accept-Language` language. No session; rate-limited per IP.',
      },
    },
  )

export default linkPreviewController
