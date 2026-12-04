import Elysia, { t } from 'elysia'
import { requireAuth } from '../../middleware/auth.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { logError } from '../../lib/logger'
import { askDenial } from '../../lib/ask/denial'
import { meterModel } from '../../lib/ask/usage'
import { resolveAskAccess } from '../../services/ask/ask-model.service'
import { recordAskQuestion } from '../../services/ask/ask-usage.service'
import {
  createMapStyle,
  deleteMapStyle,
  generateMapStyle,
  listMapStyles,
  MapStyleGenerationError,
  MapStyleLimitError,
  MAX_MAP_STYLES,
  updateMapStyle,
} from '../../services/map-style/map-style.service'
import { MapStylePaletteSchema } from '../../types/map-style-api.types'

const Name = t.String({ minLength: 1, maxLength: 60 })
const Params = t.Object({ id: t.String() })

const app = new Elysia({ prefix: '/map-styles' })
  .use(i18nPlugin)
  .use(requireAuth)

  .get('/', async ({ user }) => ({ styles: await listMapStyles(user.id) }), {
    detail: {
      tags: ['Map styles'],
      summary: "List the user's map styles",
      description: 'Styles the user made, oldest first. Each palette overlays the built-in Charlotte style, by day and by night.',
    },
  })

  .post(
    '/',
    async ({ user, body, status, t }) => {
      try {
        return { style: await createMapStyle(user.id, body) }
      } catch (error) {
        if (error instanceof MapStyleLimitError) return status(409, { message: t('errors.mapStyle.limitReached') })
        throw error
      }
    },
    {
      body: t.Object({ name: Name, palette: MapStylePaletteSchema }),
      detail: {
        tags: ['Map styles'],
        summary: 'Save a map style',
        description: `Answers 409 once the user has ${MAX_MAP_STYLES} styles.`,
      },
    },
  )

  .patch(
    '/:id',
    async ({ user, params, body, status, t }) => {
      const style = await updateMapStyle(user.id, params.id, body)
      if (!style) return status(404, { message: t('errors.mapStyle.notFound') })
      return { style }
    },
    {
      params: Params,
      body: t.Object({ name: t.Optional(Name), palette: t.Optional(MapStylePaletteSchema) }),
      detail: { tags: ['Map styles'], summary: 'Rename or recolour a map style' },
    },
  )

  .delete(
    '/:id',
    async ({ user, params, status, t }) => {
      if (!(await deleteMapStyle(user.id, params.id))) return status(404, { message: t('errors.mapStyle.notFound') })
      return { deleted: true }
    },
    {
      params: Params,
      detail: { tags: ['Map styles'], summary: 'Delete a map style' },
    },
  )

  .post(
    '/generate',
    async ({ user, body, status, t }) => {
      const access = await resolveAskAccess(user.id)
      if (!access.allowed) {
        const denial = askDenial(access, t)
        return status(denial.code, denial.body)
      }
      const meter = meterModel(access.model)
      try {
        return await generateMapStyle(meter.model, body.description)
      } catch (error) {
        if (!(error instanceof MapStyleGenerationError)) logError('Map style generation failed', error)
        return status(502, { message: t('errors.mapStyle.generationFailed') })
      } finally {
        recordAskQuestion(user.id, access.keySource, meter.totals).catch(error =>
          logError('Recording Ask usage failed', error),
        )
      }
    },
    {
      body: t.Object({ description: t.String({ minLength: 1, maxLength: 300 }) }),
      detail: {
        tags: ['Map styles'],
        summary: 'Design a map style from a description',
        description:
          'Returns a name and a palette for the described look without saving it. Runs on the same model and monthly allowance as Ask, and counts as one Ask question; it answers 429, 403 or 501 with the same `reason` as `POST /ask` when Ask is unavailable, and 502 when the model returns an unusable palette.',
      },
    },
  )

export default app
