import ParchmentKit

/// Default templates projected into layers and groups with the user's state applied, from `default-layer-state.ts`.
nonisolated enum DefaultLayerState {
    static func project(_ template: LayerTemplate, state: DefaultStateRow?, visibilityOverride: Bool?) -> Layer {
        Layer(
            id: template.templateId,
            name: template.name,
            type: template.type ?? "custom",
            icon: template.icon,
            showInLayerSelector: state?.showInLayerSelector ?? template.showInLayerSelector ?? false,
            visible: visibilityOverride ?? state?.visible ?? template.visible ?? false,
            order: state?.order ?? template.order ?? 0,
            groupId: state?.groupId ?? template.groupId,
            isSubLayer: template.isSubLayer ?? false,
            integrationId: template.integrationId,
            archivedAt: state?.archivedAt,
            configuration: template.configuration
        )
    }

    static func project(_ template: LayerGroupTemplate, state: DefaultStateRow?, visibilityOverride: Bool?) -> LayerGroup {
        LayerGroup(
            id: template.templateId,
            name: template.name,
            icon: template.icon,
            showInLayerSelector: state?.showInLayerSelector ?? template.showInLayerSelector ?? false,
            visible: visibilityOverride ?? state?.visible ?? template.visible ?? false,
            order: state?.order ?? template.order ?? 0,
            parentGroupId: state?.parentGroupId ?? template.parentGroupId,
            integrationId: template.integrationId,
            archivedAt: state?.archivedAt,
            basemapGroup: template.basemapGroup
        )
    }

    /// A sidecar patch on the row, as the server applies it: `null` clears a field, `archived` stamps `archivedAt`.
    static func apply(_ patch: [String: JSONValue], to row: inout DefaultStateRow) {
        for (key, value) in patch {
            switch key {
            case "hidden": row.hidden = value.boolValue
            case "visible": row.visible = value.boolValue
            case "enabled": row.enabled = value.boolValue
            case "showInLayerSelector": row.showInLayerSelector = value.boolValue
            case "order": row.order = value.numberValue
            case "groupId": row.groupId = value.stringValue
            case "parentGroupId": row.parentGroupId = value.stringValue
            case "archived": row.archivedAt = value.boolValue == true ? (row.archivedAt ?? ISODate.format(.now)) : nil
            default: break
            }
        }
    }
}
