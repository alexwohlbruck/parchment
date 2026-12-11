import {
  DEFAULT_GROUP_TEMPLATES,
  DEFAULT_LAYER_TEMPLATES,
  resolveProxyUrls,
} from '../../constants/default-layers'
import {
  publicLayerTemplates,
  type DefaultTemplates,
} from '../../lib/library/public-layer-templates'

/** The default templates with tile URLs resolved; signed out, only the public ones. */
export function getDefaultTemplates(signedIn: boolean): DefaultTemplates {
  // SERVER_ORIGIN is the canonical public origin; falling back to localhost
  // would emit mixed-content tile URLs on an https deployment.
  const serverUrl =
    process.env.SERVER_URL || process.env.SERVER_ORIGIN || 'http://localhost:5000'
  const all = { layers: DEFAULT_LAYER_TEMPLATES, groups: DEFAULT_GROUP_TEMPLATES }
  const { layers, groups } = signedIn ? all : publicLayerTemplates(all)
  return {
    layers: layers.map((t) => ({
      ...t,
      configuration: resolveProxyUrls(t.configuration, serverUrl),
    })),
    groups,
  }
}
