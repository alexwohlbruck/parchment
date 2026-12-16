import { z } from 'zod'
import { REASONING_EFFORTS, type LanguageModelOption } from '@server/types/language-model.types'
import { listOpenRouterModels } from '@/services/integrations/integrations.service'
import type { IntegrationDefinition } from '@/types/integrations.types'
import {
  DependencyType,
  type Dependency,
  type Config,
} from '@/components/ui/auto-form/interface'

// TODO: i18n translate error messages

const toPickerOption = (model: LanguageModelOption) => ({
  value: model.id,
  label: model.name,
  detail: [model.provider, model.inputPrice ? `$${model.inputPrice}/M` : 'Free'].filter(Boolean).join(' · '),
})

export interface SchemaConfig {
  fieldConfig?: Config<any>
  dependencies?: Dependency<any>[]
}

/** Per-schema field config and dependencies for AutoForm. */
export const schemaConfigs: Partial<Record<string, SchemaConfig>> = {
  apiKeySchema: {
    fieldConfig: {
      apiKey: {
        label: 'API Key',
      },
    },
  },
  mangroveSchema: {
    fieldConfig: {
      signerClientId: {
        label: 'Signer client ID',
        description:
          'Lets people sign in with Mangrove to write reviews. Request one from the Mangrove project with this app’s /oauth/mangrove.html redirect URIs.',
      },
    },
  },
  firmsMapKeySchema: {
    fieldConfig: {
      apiKey: {
        label: 'MAP_KEY',
      },
    },
  },
  esriSchema: {
    fieldConfig: {
      apiKey: {
        label: 'API key',
        description: 'An ArcGIS Location Platform key with the Basemaps privilege',
        inputProps: { type: 'password', autocomplete: 'new-password' },
      },
    },
  },
  serpapiSchema: {
    fieldConfig: {
      apiKey: {
        label: 'API key',
        description: 'From serpapi.com. Each price check is one search',
        inputProps: { type: 'password', autocomplete: 'new-password' },
      },
    },
  },
  liteapiSchema: {
    fieldConfig: {
      apiKey: {
        label: 'API key',
        description: 'From Developer tools in the Nuitée Connect dashboard. A sandbox key prices without booking',
        inputProps: { type: 'password', autocomplete: 'new-password' },
      },
      whitelabelUrl: {
        label: 'White-label site',
        description: 'Your booking site, where guests check out',
        inputProps: { placeholder: 'https://book.example.com' },
      },
    },
  },
  openrouterSchema: {
    fieldConfig: {
      apiKey: {
        label: 'API key',
      },
      model: {
        label: 'Model',
        component: 'suggest',
        inputProps: { placeholder: 'Muse Ember 1.1' },
        picker: {
          pinned: [
            { value: 'meta/muse-ember-1.1', label: 'Muse Ember 1.1' },
            { value: 'anthropic/claude-haiku-5.5', label: 'Claude Haiku 5.5' },
            { value: 'openai/gpt-6.2-sol', label: 'GPT-6.2 Sol' },
            { value: 'anthropic/claude-sonnet-5.5', label: 'Claude Sonnet 5.5' },
          ],
          load: async () => (await listOpenRouterModels()).map(toPickerOption),
          pinnedHeading: 'Recommended',
          optionsHeading: 'All models',
          searchPlaceholder: 'Search models',
          customLabel: id => `Use ${id}`,
          emptyLabel: 'No models match',
        },
      },
      reasoningEffort: {
        label: 'Thinking',
        description: 'Less thinking answers faster',
        inputProps: { placeholder: 'Minimal' },
      },
    },
  },
  quackbackSchema: {
    fieldConfig: {
      widgetSecret: {
        label: 'Widget signing secret',
        description:
          'Optional. Enables feedback portal login. Copy from Quackback Settings → Widget → Install, and enable Widget sign-in under Portal access.',
        inputProps: { type: 'password', autocomplete: 'new-password' },
      },
      url: {
        label: 'Instance URL',
        description: 'Base URL of your Quackback instance',
        inputProps: {
          placeholder: 'https://feedback.example.com',
        },
      },
      apiKey: {
        label: 'API Key',
        description:
          'Must be an admin-role key — attributing a post to its author is admin-gated, and a member key files everything under itself.',
        inputProps: {
          placeholder: 'qb_...',
        },
      },
    },
  },
  openstreetmapSystemSchema: {
    fieldConfig: {
      server: {
        label: 'Server',
        description: 'Which OpenStreetMap instance to connect to',
      },
      customServerUrl: {
        label: 'Custom Server URL',
        inputProps: {
          placeholder: 'https://your-osm-instance.example.com',
        },
      },
      clientId: {
        label: 'Client ID',
      },
      clientSecret: {
        label: 'Client Secret',
      },
      redirectUri: {
        label: 'Redirect URI',
        description:
          'Must match the redirect URI registered in your OSM OAuth app. HTTPS is required by OSM.',
        inputProps: {
          placeholder:
            'https://your-server.example.com/integrations/osm/callback',
        },
      },
    },
    dependencies: [
      {
        sourceField: 'server',
        targetField: 'customServerUrl',
        type: DependencyType.HIDES,
        when: (serverValue: string) => serverValue !== 'custom',
      },
      {
        sourceField: 'server',
        targetField: 'customServerUrl',
        type: DependencyType.REQUIRES,
        when: (serverValue: string) => serverValue === 'custom',
      },
    ],
  },
}

export const configSchemas: Record<
  IntegrationDefinition['configSchema'],
  z.ZodTypeAny
> = {
  apiKeySchema: z.object({
    apiKey: z.string().min(1, 'API Key is required').describe('public'),
  }),

  firmsMapKeySchema: z.object({
    apiKey: z.string().min(1, 'MAP_KEY is required').describe('public'),
  }),

  esriSchema: z.object({
    apiKey: z.string().min(1, 'API key is required'),
  }),

  hostConfigSchema: z.object({
    host: z.string().url('Please enter a valid URL'),
    apiKey: z.string().min(1, 'API Key is required'),
  }),

  oauthConfigSchema: z.object({
    clientId: z.string().min(1, 'Client ID is required'),
    clientSecret: z.string().min(1, 'Client Secret is required'),
  }),

  openstreetmapSystemSchema: z.object({
    server: z
      .enum(['production', 'sandbox', 'custom'])
      .default('production')
      .describe('public'),
    customServerUrl: z
      .string()
      .url('Please enter a valid URL')
      .optional()
      .describe('public'),
    clientId: z.string().min(1, 'Client ID is required'),
    clientSecret: z.string().optional(),
    redirectUri: z.string().url('Please enter a valid URL').optional(),
  }),

  serpapiSchema: z.object({
    apiKey: z.string().min(1, 'API key is required'),
  }),

  liteapiSchema: z.object({
    apiKey: z.string().min(1, 'API key is required'),
    whitelabelUrl: z.string().url('Please enter a valid URL').startsWith('https://', 'Use an https URL'),
  }),

  openrouterSchema: z.object({
    apiKey: z.string().min(1, 'API key is required'),
    model: z.string().optional(),
    reasoningEffort: z.enum(REASONING_EFFORTS).optional(),
  }),

  quackbackSchema: z.object({
    widgetSecret: z.string().optional(),
    url: z.string().url('Please enter a valid URL'),
    apiKey: z.string().min(1, 'API key is required'),
  }),

  nominatimSchema: z.object({
    host: z
      .string()
      .url('Please enter a valid URL')
      .default('https://nominatim.openstreetmap.org'),
  }),

  overpassSchema: z.object({
    host: z
      .string()
      .url('Please enter a valid URL')
      .default('https://overpass-api.de/api/interpreter'),
  }),

  googleMapsSchema: z.object({
    apiKey: z.string().min(1, 'API Key is required'),
  }),

  foursquareSchema: z.object({
    apiKey: z.string().min(1, 'API Key is required'),
  }),

  peliasSchema: z.object({
    host: z.string().url('Please enter a valid URL'),
  }),

  mapboxSchema: z.object({
    accessToken: z
      .string()
      .min(1, 'Access token is required')
      .describe('public'),
  }),

  valhallaSchema: z.object({
    host: z.string().url('Please enter a valid URL'),
  }),

  graphhopperSchema: z
    .object({
      host: z
        .string()
        .url('Please enter a valid URL')
        .optional()
        .default('https://graphhopper.com/api/1'),
      apiKey: z.string().min(1, 'API Key is required').optional(),
    })
    .refine(data => data.host || data.apiKey, {
      message:
        'Either host (for self-hosted) or API Key (for GraphHopper API) is required',
      path: ['host'],
    }),

  mapillarySchema: z.object({
    accessToken: z
      .string()
      .min(1, 'Access token is required')
      .describe('public'),
  }),

  transitlandSchema: z.object({
    apiKey: z.string().min(1, 'API Key is required'),
  }),

  geoapifySchema: z.object({
    apiKey: z.string().min(1, 'API Key is required'),
  }),

  wikidataSchema: z.object({
    // Wikidata doesn't require any configuration
  }),

  wikipediaSchema: z.object({
    // Wikipedia doesn't require any configuration
  }),

  wikimediaSchema: z.object({
    // Wikimedia Commons doesn't require any configuration
  }),

  mangroveSchema: z.object({
    signerClientId: z.string().optional().describe('public'),
  }),

  barrelmanSchema: z.object({
    // The hosted instance, as with the other services that offer one. The
    // previous default assumed barrelman was something you ran yourself,
    // which was true before it had a public host — it left every new
    // integration pointing at a port that answers on a developer's laptop
    // and nowhere else.
    //
    // Self-hosting is still first-class: overwrite this with your own origin.
    host: z
      .string()
      .url('Please enter a valid URL')
      .default('https://api.barrelman.dev'),
    apiKey: z.string().optional(),
    routingHost: z
      .string()
      .url('Please enter a valid URL')
      .optional()
      .describe(
        'Another Barrelman to route through. The host above answers when it cannot.',
      ),
    routingApiKey: z
      .string()
      .optional()
      .describe('API key for the routing host, if it differs'),
  }),

  axiomSchema: z.object({
    endpoint: z
      .string()
      .url('Please enter a valid URL')
      .optional()
      .default('https://api.axiom.co'),
    apiToken: z.string().min(1, 'API token is required'),
    dataset: z.string().min(1, 'Dataset name is required'),
  }),

  openstreetmapOAuthSchema: z.object({
    // No user-editable fields — config is managed by OAuth2 flow
  }),

  dawarichSchema: z.object({
    url: z
      .string()
      .url('Please enter a valid URL')
      .describe('Base URL of your Dawarich instance'),
    apiToken: z
      .string()
      .min(1, 'API token is required')
      .describe('API token from your Dawarich account'),
  }),
}
