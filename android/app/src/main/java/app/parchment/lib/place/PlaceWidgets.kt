package app.parchment.lib.place

import app.parchment.types.WidgetDataType
import app.parchment.types.WidgetDescriptor
import app.parchment.types.WidgetResponse
import app.parchment.types.WidgetType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement

// The pure parts of the web's composables/place/useWidgets.ts.

/** Widget types the apps draw; `transit` waits for the Transit feature. */
val SUPPORTED_WIDGETS = setOf(WidgetType.RELATED_PLACES, WidgetType.OSM_TAGS, WidgetType.BIKESHARE)

/** The tab id a related-places widget registers: `related:<strategy>`. */
fun relatedTabId(strategy: String) = "related:$strategy"

/** Related tabs sort after Reviews: parent, then admin, then children. */
fun relatedTabOrder(strategy: String) = when (strategy) {
    "children" -> 22
    "admin" -> 21
    else -> 20
}

/** `type`, or `type:<strategy>`, so several related-places widgets coexist. */
fun descriptorKey(descriptor: WidgetDescriptor): String =
    descriptor.params["strategy"]?.contentOrNull?.let { "${descriptor.type}:$it" } ?: descriptor.type

@PublishedApi internal val widgetJson = Json { ignoreUnknownKeys = true }

/** The response's value as [T], or null when it doesn't decode (a bike-share dock with no station is `null`). */
inline fun <reified T> WidgetResponse.decode(): T? = runCatching { widgetJson.decodeFromJsonElement<T>(data.value) }.getOrNull()

/** A static descriptor's response, serialised into its `staticData` param; null when absent or unreadable. */
fun staticWidgetData(descriptor: WidgetDescriptor): WidgetResponse? {
    if (descriptor.dataType != WidgetDataType.STATIC) return null
    val raw = descriptor.params["staticData"]?.contentOrNull ?: return null
    return runCatching { widgetJson.decodeFromString<WidgetResponse>(raw) }.getOrNull()
}

/** An async descriptor's request query: its params, plus the route's `complex`. */
fun widgetQuery(descriptor: WidgetDescriptor, complex: Boolean): Map<String, String> =
    descriptor.params.mapNotNull { (k, v) -> v.contentOrNull?.let { k to it } }.toMap() +
        (if (complex) mapOf("complex" to "1") else emptyMap())
