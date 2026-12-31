package app.parchment.components.about

import androidx.compose.runtime.getValue
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.openExternally
import app.parchment.components.ui.openInAppBrowser
import app.parchment.components.ui.rememberSharedAxisX
import app.parchment.components.ui.t
import app.parchment.lib.AppInfo
import app.parchment.lib.about.Credits
import app.parchment.lib.about.FlagCredit
import app.parchment.lib.about.MapAttribution
import app.parchment.lib.about.SocialLink
import kotlinx.coroutines.delay

private enum class AboutPage { Home, Contributors, OpenSource, FlagCredits }

/** `AboutDialog.vue` as a full-height sheet: the brand, the map's credits, contributors, open source and social links. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutSheet(launchPage: String? = null) {
    val about = LocalAppContainer.current.aboutStore
    LaunchedEffect(launchPage) { if (launchPage != null) about.open.value = true }
    val open by about.open.collectAsStateWithLifecycle()
    if (!open) return
    val credits = about.credits
    LaunchedEffect(Unit) { about.loadFlagCredits() }
    val flagCredits by about.flagCredits.collectAsStateWithLifecycle()
    val readAttributions by about.mapAttributions.collectAsStateWithLifecycle()
    // A map recreated under the open sheet, as on a theme change, loads its style a moment later.
    val mapData by produceState(emptyList<MapAttribution>(), readAttributions) {
        repeat(10) {
            value = Credits.mapData(readAttributions(), credits.links.poweredBy)
            if (value.isNotEmpty()) return@produceState
            delay(500)
        }
    }
    val pages = remember { mutableStateListOf(AboutPage.Home).apply { launchPage(launchPage)?.let(::add) } }
    val axis = rememberSharedAxisX()
    ModalBottomSheet(
        onDismissRequest = { about.open.value = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        NavDisplay(
            backStack = pages,
            onBack = { pages.removeAt(pages.lastIndex) },
            modifier = Modifier.fillMaxHeight(),
            transitionSpec = { axis.forward() },
            popTransitionSpec = { axis.backward() },
            predictivePopTransitionSpec = { axis.backward() },
            entryProvider = { page ->
                NavEntry(page) {
                    when (page) {
                        AboutPage.Home -> AboutHome(credits, mapData, flagCredits.size) { pages.add(it) }
                        AboutPage.Contributors -> SubPage(t("attribution.contributors"), { pages.removeAt(pages.lastIndex) }) { contributors(credits) }
                        AboutPage.OpenSource -> SubPage(t("attribution.openSource"), { pages.removeAt(pages.lastIndex) }) { openSource(credits) }
                        AboutPage.FlagCredits -> SubPage(t("attribution.flagCredits"), { pages.removeAt(pages.lastIndex) }) { flagCredits(flagCredits) }
                    }
                }
            },
        )
    }
}

@Composable
private fun AboutHome(credits: Credits, mapData: List<MapAttribution>, flagCount: Int, onOpen: (AboutPage) -> Unit) {
    val context = LocalContext.current
    val links = credits.links
    LazyColumn(Modifier.fillMaxHeight(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
        item { AboutHeader() }
        item {
            Group(t("attribution.poweredBy")) {
                links.poweredBy.forEachIndexed { index, link ->
                    if (index > 0) GroupDivider()
                    ExternalRow(link.name, { openInAppBrowser(context, link.url) })
                }
            }
        }
        if (mapData.isNotEmpty()) item {
            Group(t("attribution.mapData")) {
                mapData.forEachIndexed { index, attribution ->
                    if (index > 0) GroupDivider()
                    ExternalRow(attribution.title, attribution.url?.let { url -> { openInAppBrowser(context, url) } })
                }
            }
        }
        item {
            Group(null) {
                CompactListRow(
                    headline = { Text(t("attribution.contributors")) },
                    onClick = { onOpen(AboutPage.Contributors) },
                    trailing = { Detail(credits.contributors.joinToString { it.name }) },
                )
                GroupDivider()
                CompactListRow(
                    headline = { Text(t("attribution.openSource")) },
                    onClick = { onOpen(AboutPage.OpenSource) },
                    trailing = { Detail(t("attribution.openSourceCount", count = credits.projectCount)) },
                )
                if (flagCount > 0) {
                    GroupDivider()
                    CompactListRow(
                        headline = { Text(t("attribution.flagCredits")) },
                        onClick = { onOpen(AboutPage.FlagCredits) },
                        trailing = { Detail(t("attribution.flagCount", count = flagCount)) },
                    )
                }
            }
        }
        item {
            FilledTonalButton(
                onClick = { openInAppBrowser(context, links.contribute) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 48.dp),
            ) {
                Icon(painterResource(R.drawable.ic_brand_openstreetmap), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(t("attribution.contribute"))
            }
        }
        item { SocialLinks(links.social) }
        item {
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().navigationBarsPadding(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text(t("attribution.madeWith"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    links.author.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable { openInAppBrowser(context, links.author.url) }.padding(horizontal = 4.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** The mark, the name in the system serif, and the version, over the antique world map fading into the sheet. */
@Composable
private fun AboutHeader() {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(Modifier.fillMaxWidth().height(232.dp), contentAlignment = Alignment.Center) {
        Image(
            painterResource(R.drawable.about_world_map),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = ColorFilter.tint(ink),
            alpha = 0.35f,
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.Black, 0.5f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painterResource(R.drawable.parchment_logo), contentDescription = null, tint = ink, modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                AppInfo.NAME,
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() },
            )
            Text("v${AppInfo.VERSION}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SocialLinks(links: List<SocialLink>) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        links.forEach { link ->
            FilledTonalButton(
                onClick = { openExternally(context, link.url) },
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(painterResource(socialIcon(link.id)), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(link.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

private fun socialIcon(id: String) = when (id) {
    "github" -> R.drawable.ic_brand_github
    "x" -> R.drawable.ic_brand_x
    "threads" -> R.drawable.ic_brand_threads
    else -> R.drawable.ic_brand_instagram
}

@Composable
private fun SubPage(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxHeight()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = t("general.back")) }
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        }
        LazyColumn(Modifier.fillMaxHeight(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp), content = content)
    }
}

private fun LazyListScope.contributors(credits: Credits) {
    item {
        Group(null) {
            credits.contributors.forEachIndexed { index, contributor ->
                if (index > 0) GroupDivider()
                CompactListRow(headline = { Text(contributor.name) }, supporting = { Text(t(contributor.creditKey)) })
            }
        }
    }
}

private fun LazyListScope.openSource(credits: Credits) {
    credits.openSource.forEach { group ->
        item(key = group.name ?: "open-data") {
            val context = LocalContext.current
            Group(group.name ?: t("attribution.openData")) {
                group.projects.forEachIndexed { index, project ->
                    if (index > 0) GroupDivider()
                    ExternalRow(project.name, { openInAppBrowser(context, project.url) }, detail = project.license)
                }
            }
        }
    }
}

private fun LazyListScope.flagCredits(credits: List<FlagCredit>) {
    item {
        val context = LocalContext.current
        Group(t("attribution.flagsScaled")) {
            credits.forEachIndexed { index, credit ->
                if (index > 0) GroupDivider()
                CompactListRow(
                    headline = { Text(credit.title) },
                    supporting = { Text(credit.author) },
                    onClick = { openInAppBrowser(context, credit.source) },
                    trailing = { TextButton(onClick = { openInAppBrowser(context, credit.licenseUrl) }) { Text(credit.license) } },
                )
            }
        }
    }
}

/** A titled block of rows on a raised surface, as Settings groups its rows. */
@Composable
private fun Group(title: String?, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        title?.let {
            Text(
                it,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp).semantics { heading() },
            )
        }
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column { content() }
        }
    }
}

@Composable
private fun GroupDivider() = HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun ExternalRow(title: String, onClick: (() -> Unit)?, detail: String? = null) {
    CompactListRow(
        headline = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        onClick = onClick,
        trailing = if (onClick != null || detail != null) {
            {
                Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (onClick != null) Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        } else null,
    )
}

@Composable
private fun Detail(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, modifier = Modifier.padding(start = 4.dp, end = 8.dp))
    }
}

private fun launchPage(name: String?) = when (name) {
    "contributors" -> AboutPage.Contributors
    "open-source" -> AboutPage.OpenSource
    "flags" -> AboutPage.FlagCredits
    else -> null
}
