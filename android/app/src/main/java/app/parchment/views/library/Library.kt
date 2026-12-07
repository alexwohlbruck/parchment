package app.parchment.views.library

import androidx.compose.animation.AnimatedContent
import app.parchment.components.ui.rememberSharedAxisX
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.layers.isVirtualLayerId
import app.parchment.router.LibraryKind
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.views.library.canvas.Canvases
import app.parchment.views.library.collections.Collections
import app.parchment.views.library.layers.Layers
import app.parchment.views.library.routes.Routes
import app.parchment.views.library.trips.Trips

/** `Library.vue`: the tabs, each a route of its own with its unarchived count, and the Archived footer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Library(route: Route.Library) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val collections by container.collectionsStore.collections.collectAsStateWithLifecycle()
    val routes by container.routesStore.routes.collectAsStateWithLifecycle()
    val trips by container.savedTripsStore.trips.collectAsStateWithLifecycle()
    val layers by container.layersStore.library.collectAsStateWithLifecycle()
    val canvases by container.canvasesStore.canvases.collectAsStateWithLifecycle()
    val archivedAt = mapOf(
        LibraryKind.Collections to collections.map { it.archivedAt },
        LibraryKind.Routes to routes.map { it.archivedAt },
        LibraryKind.Trips to trips.map { it.archivedAt },
        LibraryKind.Canvases to canvases.map { it.archivedAt },
    )
    val counts = archivedAt.mapValues { (_, dates) -> dates.count { it == null } } +
        (LibraryKind.Layers to layers.layers.count { !isVirtualLayerId(it.id) })
    val archived = archivedAt.mapValues { (_, dates) -> dates.count { it != null } } + (LibraryKind.Layers to layers.archived.size)

    Column(Modifier.fillMaxSize()) {
        SheetHeader(t("library.title"))
        if (LIBRARY_READ !in permissions) {
            UpgradeMessage()
            return
        }
        PrimaryScrollableTabRow(selectedTabIndex = route.tab.ordinal, edgePadding = 16.dp, containerColor = Color.Transparent) {
            LibraryKind.entries.forEach { kind ->
                val count = counts[kind] ?: 0
                Tab(
                    selected = kind == route.tab,
                    onClick = { navigator.replace(Route.Library(kind)) },
                    text = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t("palette.commands.goto.pages.${kind.segment}"))
                            if (count > 0) Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        }
                    },
                )
            }
        }
        val axis = rememberSharedAxisX()
        AnimatedContent(
            route,
            transitionSpec = { axis.between(ahead = targetState.tab.ordinal > initialState.tab.ordinal) },
            contentKey = { it.tab },
            label = "library-tab",
            modifier = Modifier.weight(1f),
        ) { shown ->
            when (shown.tab) {
                LibraryKind.Collections -> Collections()
                LibraryKind.Routes -> Routes()
                LibraryKind.Layers -> Layers()
                LibraryKind.Canvases -> Canvases()
                LibraryKind.Trips -> Trips()
            }
        }
        val archivedCount = archived[route.tab] ?: 0
        if (archivedCount > 0) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TextButton(
                onClick = { navigator.navigate(Route.LibraryArchive(route.tab)) },
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp),
            ) {
                LucideIcon("Archive", 16.dp, tint = LocalContentColor.current)
                Text("${t("library.archived")} · $archivedCount", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** The web's `UpgradeBanner feature="library" required-tier="basic"`, without a purchase button until Billing. */
@Composable
private fun UpgradeMessage() {
    val tier = t("settings.billing.plan.basic")
    EmptyState(t("subscription.upgradeBanner.title", mapOf("tier" to tier)), t("subscription.upgradeBanner.description", mapOf("tier" to tier))) {
        LucideIcon("Sparkles", 32.dp, tint = LocalContentColor.current)
    }
}

private const val LIBRARY_READ = "library:read"
