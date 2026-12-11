package app.parchment.lib.layers

/** The user's sidecar row for a template, or null when they have none. */
typealias StateLookup = (templateId: String) -> DefaultStateRow?

/** The user's own decision about a template, falling back to whether a fresh library ships with it. */
fun isTemplateAdded(template: DefaultTemplateLike, state: DefaultStateRow?): Boolean {
    state?.hidden?.let { return !it }
    return template.installedByDefault ?: true
}

private fun effectiveParentId(template: GroupTemplateLike, state: DefaultStateRow?) =
    state?.parentGroupId ?: template.parentGroupId

private fun effectiveGroupId(template: LayerTemplateLike, state: DefaultStateRow?) =
    state?.groupId ?: template.groupId

/**
 * Template ids of the default groups in the library. A group counts only when every default
 * ancestor does too; a parent that isn't a template is a user-owned group, always present.
 */
fun resolveAddedGroupIds(groupTemplates: List<GroupTemplateLike>, getGroupState: StateLookup): Set<String> {
    val byId = groupTemplates.associateBy { it.templateId }
    val added = mutableSetOf<String>()
    val resolving = mutableSetOf<String>()

    fun resolve(template: GroupTemplateLike): Boolean {
        val id = template.templateId
        if (id in added) return true
        if (!resolving.add(id)) return false
        try {
            val state = getGroupState(id)
            if (!isTemplateAdded(template, state)) return false
            val parent = effectiveParentId(template, state)?.let(byId::get)
            if (parent != null && !resolve(parent)) return false
            added += id
            return true
        } finally {
            resolving -= id
        }
    }

    groupTemplates.forEach(::resolve)
    return added
}

/** Whether a layer template is in the library. A layer inside a removed default group goes with it. */
fun isLayerTemplateAdded(
    template: LayerTemplateLike,
    getLayerState: StateLookup,
    addedGroupIds: Set<String>,
    groupTemplateIds: Set<String>,
): Boolean {
    val state = getLayerState(template.templateId)
    if (!isTemplateAdded(template, state)) return false
    val groupId = effectiveGroupId(template, state)
    if (groupId != null && groupId in groupTemplateIds) return groupId in addedGroupIds
    return true
}
