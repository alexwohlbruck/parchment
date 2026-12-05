package app.parchment.lib.identity

import app.parchment.types.PermissionId

/** The web's `PermissionRule`: every permission in [all], or any one of [any]. */
data class PermissionRule(val all: List<PermissionId> = emptyList(), val any: List<PermissionId> = emptyList()) {
    fun allows(granted: Set<String>): Boolean =
        (all.isNotEmpty() && all.all { it.id in granted }) || any.any { it.id in granted }
}
