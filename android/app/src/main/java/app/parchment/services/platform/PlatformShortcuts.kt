package app.parchment.services.platform

import android.content.Context
import android.content.Intent
import app.parchment.MainActivity
import android.content.pm.ShortcutManager
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.parchment.R
import app.parchment.lib.i18n.Translate
import app.parchment.lib.platform.PlatformSnapshot
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.types.FrequentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The launcher's shortcuts (23e): Search and Directions, then *Directions to* each frequent, at most four in all; and a
 * place pinned to the home screen. Rebuilt whenever the snapshot changes, with no network.
 */
object PlatformShortcuts {
    private const val MAX = 4
    private const val SEARCH = "search"
    private const val DIRECTIONS = "directions"
    private const val FREQUENT_PREFIX = "directions-to-"
    private const val SHARE_PREFIX = "share-collection-"
    private const val SHARE_CATEGORY = "app.parchment.category.SAVE_TO_COLLECTION"

    /** ShortcutManager blocks on a system service that can stall start-up, so its calls run here, one at a time, in order. */
    private val queue = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    fun publish(context: Context, snapshot: PlatformSnapshot, t: Translate) = queue.launch {
        val fixed = listOf(
            ShortcutInfoCompat.Builder(context, SEARCH)
                .setShortLabel(t("platform.shortcuts.search"))
                .setIcon(IconCompat.createWithResource(context, R.drawable.shortcut_search))
                .setIntent(PlatformIntents.search(context))
                .setRank(0)
                .build(),
            ShortcutInfoCompat.Builder(context, DIRECTIONS)
                .setShortLabel(t("platform.shortcuts.directions"))
                .setIcon(IconCompat.createWithResource(context, R.drawable.shortcut_directions))
                .setIntent(PlatformIntents.directions(context))
                .setRank(1)
                .build(),
        )
        val frequents = snapshot.frequents.take(MAX - fixed.size).mapIndexed { i, place ->
            ShortcutInfoCompat.Builder(context, FREQUENT_PREFIX + place.id)
                .setShortLabel(place.label)
                .setLongLabel(t("platform.shortcuts.directionsTo", mapOf("place" to place.label)))
                .setIcon(IconCompat.createWithResource(context, if (place.frequentType == FrequentType.HOME) R.drawable.shortcut_home else R.drawable.shortcut_directions))
                .setIntent(PlatformIntents.directionsTo(context, place))
                .setRank(fixed.size + i)
                .build()
        }
        val launcher = fixed + frequents
        val others = ShortcutManagerCompat.getDynamicShortcuts(context).filter { info -> info.id.startsWith(SHARE_PREFIX) }
        ShortcutManagerCompat.setDynamicShortcuts(context, others + launcher)
    }

    /** Direct Share targets for [collections], kept off the launcher's long-press menu. */
    fun publishShareTargets(context: Context, collections: List<Pair<String, String>>) = queue.launch {
        val current = ShortcutManagerCompat.getDynamicShortcuts(context).map { it.id }.filter { it.startsWith(SHARE_PREFIX) }
        val next = collections.mapIndexed { i, (id, name) ->
            ShortcutInfoCompat.Builder(context, SHARE_PREFIX + id)
                .setShortLabel(name)
                .setLongLived(true)
                .setCategories(setOf(SHARE_CATEGORY))
                .setIcon(IconCompat.createWithResource(context, R.drawable.shortcut_collection))
                .setIntent(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW))
                .setExcludedFromSurfaces(ShortcutInfoCompat.SURFACE_LAUNCHER)
                .setRank(i)
                .build()
        }
        ShortcutManagerCompat.removeDynamicShortcuts(context, current - next.map { it.id }.toSet())
        next.forEach { ShortcutManagerCompat.pushDynamicShortcut(context, it) }
    }

    /** The collection a Direct Share target files into, from the shortcut id the share sheet passes. */
    fun collectionOfShareShortcut(id: String): String? = id.takeIf { it.startsWith(SHARE_PREFIX) }?.removePrefix(SHARE_PREFIX)

    /** Tells the launcher a frequent's shortcut was used, so it ranks it. */
    fun reportUsed(context: Context, placeId: String) = queue.launch { ShortcutManagerCompat.reportShortcutUsed(context, FREQUENT_PREFIX + placeId) }

    fun canPin(context: Context): Boolean = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    /** *Add to Home screen* on a place page: an icon that opens [path]. */
    fun pin(context: Context, path: String, label: String) {
        val info = ShortcutInfoCompat.Builder(context, "place:$path")
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithResource(context, R.drawable.shortcut_place))
            .setIntent(PlatformIntents.openPath(context, path))
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, info, null)
    }

    /** Sign-out: no frequent of the account stays on the launcher, and pinned places stop opening. */
    fun clear(context: Context) = queue.launch {
        val frequents = ShortcutManagerCompat.getDynamicShortcuts(context).map { it.id }.filter { it.startsWith(FREQUENT_PREFIX) || it.startsWith(SHARE_PREFIX) }
        ShortcutManagerCompat.removeDynamicShortcuts(context, frequents)
        context.getSystemService(ShortcutManager::class.java)?.pinnedShortcuts?.map { it.id }?.filter { it.startsWith("place:") }?.takeIf { it.isNotEmpty() }
            ?.let { ShortcutManagerCompat.disableShortcuts(context, it, null) }
    }
}
