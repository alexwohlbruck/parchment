package app.parchment.wear.services.place

import app.parchment.lib.api.ApiClient
import app.parchment.lib.library.CreateBookmarkParams
import app.parchment.lib.library.isSamePlace
import app.parchment.lib.watch.WatchPlace
import app.parchment.types.Bookmark
import app.parchment.types.Place
import app.parchment.wear.lib.place.SaveTarget
import app.parchment.wear.lib.place.detailsQuery
import app.parchment.wear.lib.place.savedBookmarkChange
import java.net.URLEncoder

/** A place page's calls (31o), with the watch's own session. */
class WatchPlaceService(private val api: ApiClient) {
    /** `GET /places/details?fields=watch`. */
    suspend fun details(place: WatchPlace): Place {
        val query = detailsQuery(place).entries.joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")}" }
        return api.get("/places/details?$query", timeoutMs = TIMEOUT_MS)
    }

    /** Files [fields] under [target] as the phone does: tags or files the bookmark it already has, else makes one. */
    suspend fun save(fields: CreateBookmarkParams, target: SaveTarget) {
        val existing = api.get<List<Bookmark>>("/library/bookmarks", timeoutMs = TIMEOUT_MS).firstOrNull { isSamePlace(fields.externalIds, it.externalIds) }
        val change = savedBookmarkChange(fields, existing, target)
        if (existing == null) api.send("POST", "/library/bookmarks", change.toString(), timeoutMs = TIMEOUT_MS)
        else api.send("PUT", "/library/bookmarks/${existing.id}", change.toString(), timeoutMs = TIMEOUT_MS)
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
