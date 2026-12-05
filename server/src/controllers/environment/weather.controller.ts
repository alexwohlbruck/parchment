import { Elysia, t } from 'elysia'
import { makeIpRateLimit, tieredRateLimitHandler } from '../../middleware/rate-limit.middleware'
import { optionalAuth } from '../../middleware/auth.middleware'
import { integrationManager } from '../../services/integrations'
import { IntegrationCapabilityId } from '../../types/integration.types'
import { getLanguageCode } from '../../lib/i18n/languages'
import { getNearestStationAirQuality } from '../../services/environment/air-quality.service'
import { logError, logWarn } from '../../lib/logger'
import { i18nPlugin } from '../../middleware/i18n.middleware'

const weatherRouter = new Elysia({ prefix: '/weather' })
  .use(i18nPlugin)
  .use(optionalAuth)
  .use(makeIpRateLimit({ name: 'weather', limit: 60 }))
  /**
   * Get current weather data for a location
   * GET /weather?lat=40.7128&lng=-74.0060
   */
  .get(
    '/',
    async ({ query, t, language: requestLanguage, status }) => {
      const { lat, lng, lang } = query
      const language = lang ?? getLanguageCode(requestLanguage)

      if (lat === undefined || lng === undefined) {
        return status(400, {
          message: t('errors.weather.locationRequired'),
        })
      }

      try {
        // Get weather integration (system-level)
        const weatherIntegrations =
          integrationManager.getConfiguredIntegrationsByCapability(
            IntegrationCapabilityId.WEATHER,
          )

        if (weatherIntegrations.length === 0) {
          return status(503, {
            message: t('errors.integration.unavailable'),
          })
        }

        // Use the first (highest priority) integration
        const integrationRecord = weatherIntegrations[0]
        const integration =
          integrationManager.getCachedIntegrationInstance(integrationRecord)

        if (!integration || !integration.capabilities.weather) {
          return status(503, {
            message: t('errors.integration.unavailable'),
          })
        }

        // Call the weather capability (always metric; lang for descriptions)
        const weatherData = await integration.capabilities.weather.getWeather(
          Number(lat),
          Number(lng),
          language,
        )

        // Air quality comes ONLY from a real OpenAQ ground station — never from
        // the modeled estimate (a wrong number is worse than none). When no
        // station is available (or OpenAQ is unreachable), we leave air quality
        // off and the widget simply omits it.
        try {
          const nearest = await getNearestStationAirQuality(
            Number(lat),
            Number(lng),
          )
          if (nearest) {
            weatherData.airQuality = nearest.airQuality
            weatherData.aqiComponents = nearest.components
          }
        } catch (e) {
          logWarn('OpenAQ lookup failed; omitting air quality', e)
        }

        return weatherData
      } catch (err: any) {
        logError('Error fetching weather', err)
        return status(500, {
          message: err.message || t('errors.weather.fetchFailed'),
        })
      }
    },
    {
      query: t.Object({
        lat: t.Numeric(),
        lng: t.Numeric(),
        lang: t.Optional(t.String({ maxLength: 10, description: 'Language for weather descriptions, e.g. `es` or `pt-BR`. Unsupported languages fall back to English.' })),
      }),
      beforeHandle: tieredRateLimitHandler({ name: 'weather-client', signedIn: 30, anonymous: 10 }),
      detail: {
        tags: ['Weather'],
        summary: 'Current weather and air quality at a point',
        description: 'Each signed-in user can make 30 requests a minute; signed-out callers 10 per IP.',
      },
    },
  )

export default weatherRouter
