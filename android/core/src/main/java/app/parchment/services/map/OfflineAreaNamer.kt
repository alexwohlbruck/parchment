package app.parchment.services.map

import android.text.format.DateFormat
import app.parchment.lib.api.ApiClient
import app.parchment.lib.i18n.Translate
import app.parchment.lib.map.OfflineAreaName
import app.parchment.types.Coordinates
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

/** Names a new offline area after what covers its centre, on the phone and the watch alike ([OfflineAreaName]). */
class OfflineAreaNamer(private val api: ApiClient, private val t: Translate) {
    /** The default name when neither lookup answers within [timeoutMs]. */
    suspend fun name(
        point: Coordinates,
        taken: Collection<String>,
        savedAtMs: Long = System.currentTimeMillis(),
        timeoutMs: Long = 4_000L,
        locale: Locale = Locale.getDefault(),
    ): String = coroutineScope {
        val at = "lat=${"%.6f".format(Locale.US, point.lat)}&lng=${"%.6f".format(Locale.US, point.lng)}"
        val containers = async {
            withTimeoutOrNull(timeoutMs) { runCatching { api.get<Containers>("/places/widgets/related_places?strategy=parent&$at") }.getOrNull() }
        }
        val reverse = async {
            withTimeoutOrNull(timeoutMs) { runCatching { api.get<Reverse>("/geocoding/reverse?$at&limit=1") }.getOrNull() }
        }
        val parents = containers.await()?.data?.value?.parents.orEmpty()
        val address = reverse.await()?.results?.firstOrNull()?.address?.value
        val name = OfflineAreaName.pick(
            parents.map { OfflineAreaName.Container(it.name, it.placeType) },
            address?.neighborhood, address?.locality, address?.region,
        ) ?: t("offlineMaps.new.defaultName")
        val dated = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMd"), locale)
            .format(Instant.ofEpochMilli(savedAtMs).atZone(ZoneId.systemDefault()))
        OfflineAreaName.unique(name, taken, dated)
    }

    @Serializable private data class Containers(val data: ContainersData? = null)
    @Serializable private data class ContainersData(val value: ContainersValue? = null)
    @Serializable private data class ContainersValue(val parents: List<Parent> = emptyList())
    @Serializable private data class Parent(val name: String = "", val placeType: String? = null)

    @Serializable private data class Reverse(val results: List<ReversePlace> = emptyList())
    @Serializable private data class ReversePlace(val address: ReverseAddress? = null)
    @Serializable private data class ReverseAddress(val value: ReverseParts? = null)
    @Serializable private data class ReverseParts(val locality: String? = null, val neighborhood: String? = null, val region: String? = null)
}
