/// Membership rules for the default layer templates, from the web's `layer-templates.ts`.
/// A template is in the library until the user's own `hidden` says otherwise, and membership cascades down
/// the template tree.
nonisolated enum LayerTemplates {
    typealias StateLookup = (String) -> DefaultStateRow?

    /// The user's own decision about a template, falling back to whether a fresh library ships with it.
    static func isAdded(installedByDefault: Bool?, state: DefaultStateRow?) -> Bool {
        if let hidden = state?.hidden { return !hidden }
        return installedByDefault ?? true
    }

    /// Template ids of the default groups in the library. A group counts only when every default ancestor does.
    static func addedGroupIds(_ templates: [LayerGroupTemplate], groupState: StateLookup) -> Set<String> {
        let byId = Dictionary(templates.map { ($0.templateId, $0) }, uniquingKeysWith: { first, _ in first })
        var added = Set<String>()
        var resolving = Set<String>()

        func resolve(_ template: LayerGroupTemplate) -> Bool {
            let id = template.templateId
            if added.contains(id) { return true }
            if resolving.contains(id) { return false }
            resolving.insert(id)
            defer { resolving.remove(id) }
            let state = groupState(id)
            guard isAdded(installedByDefault: template.installedByDefault, state: state) else { return false }
            if let parentId = state?.parentGroupId ?? template.parentGroupId, let parent = byId[parentId], !resolve(parent) {
                return false
            }
            added.insert(id)
            return true
        }

        for template in templates { _ = resolve(template) }
        return added
    }

    /// Whether a layer template is in the library. A layer inside a removed default group goes with it.
    static func isLayerAdded(
        _ template: LayerTemplate,
        layerState: StateLookup,
        addedGroupIds: Set<String>,
        groupTemplateIds: Set<String>
    ) -> Bool {
        let state = layerState(template.templateId)
        guard isAdded(installedByDefault: template.installedByDefault, state: state) else { return false }
        if let groupId = state?.groupId ?? template.groupId, groupTemplateIds.contains(groupId) {
            return addedGroupIds.contains(groupId)
        }
        return true
    }
}
