package app.parchment.lib.map

/** When the zoom buttons show: the web's `controlSettings.zoom`, whose default depends on the layout. */
enum class ZoomVisibility(val id: String) {
    Always("always"), Never("never");

    companion object {
        /** The stored choice, else Always on wide layouts and Never on phones, as `getDefaultControlSettings`. */
        fun from(id: String?, wide: Boolean): ZoomVisibility = entries.find { it.id == id } ?: if (wide) Always else Never
    }
}
