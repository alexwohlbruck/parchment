import {
  LayerType,
  type DefaultLayerGroupTemplate,
  type DefaultLayerTemplate,
} from '../../types/layers.types'

export interface DefaultTemplates {
  layers: DefaultLayerTemplate[]
  groups: DefaultLayerGroupTemplate[]
}

/** What a signed-out map can use: the satellite imagery sources and their group. */
export function publicLayerTemplates({ layers, groups }: DefaultTemplates): DefaultTemplates {
  const imagery = layers.filter((layer) => layer.type === LayerType.IMAGERY)
  const groupIds = new Set(imagery.map((layer) => layer.groupId))
  return {
    layers: imagery,
    groups: groups.filter((group) => groupIds.has(group.templateId)),
  }
}
