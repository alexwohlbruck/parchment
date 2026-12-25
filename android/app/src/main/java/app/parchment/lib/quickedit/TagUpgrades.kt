package app.parchment.lib.quickedit

import app.parchment.types.TagUpgrade

/** `useTagUpgrades.ts` and `QuickEditForm.vue`'s upgrade handling: which suggestion shows, and declining a chain. */
object TagUpgrades {
    /** The suggestion to offer: one with changes the user hasn't ignored. */
    fun shown(upgrade: TagUpgrade?, ignored: Set<String>): TagUpgrade? =
        upgrade?.takeIf { it.changes.isNotEmpty() && signature(it) !in ignored }

    fun signature(upgrade: TagUpgrade): String = upgrade.changes.joinToString("\n") { "${it.key}=${it.from.orEmpty()}>${it.to.orEmpty()}" }

    /** `not:brand:wikidata` with the declined chain added, so the suggestion stops matching it. */
    fun declining(wikidata: String, tags: Map<String, String>): String =
        (tags["not:brand:wikidata"]?.split(";").orEmpty() + wikidata).joinToString(";")
}
