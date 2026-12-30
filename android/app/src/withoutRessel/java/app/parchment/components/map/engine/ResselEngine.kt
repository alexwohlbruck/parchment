package app.parchment.components.map.engine

/** This build has no Ressel library, so it isn't offered. */
val resselEngine: OptionalMapEngine? = null

@Suppress("UNUSED_PARAMETER")
internal fun carRenderer(context: android.content.Context, container: app.parchment.AppContainer, cluster: Boolean, ready: () -> Unit, failed: () -> Unit): app.parchment.components.car.CarRenderer? = null
