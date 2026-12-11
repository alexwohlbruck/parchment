package app.parchment.lib.icons

/** The drawable for a Maki name, `maki_<name>` in resource-name case; `marker` when [exists] says there is none, as `MakiIcon.vue` does. */
fun makiDrawableName(name: String, exists: (String) -> Boolean): String {
    val drawable = "maki_" + name.replace('-', '_').lowercase()
    return if (exists(drawable)) drawable else "maki_marker"
}
