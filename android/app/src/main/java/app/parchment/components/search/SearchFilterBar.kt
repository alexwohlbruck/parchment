package app.parchment.components.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.lib.search.FILTER_ON
import app.parchment.lib.search.FilterDef
import app.parchment.lib.search.FilterOption
import app.parchment.lib.search.FilterType
import app.parchment.lib.search.FilterValues
import app.parchment.lib.search.HOURS_FILTER_ID
import app.parchment.lib.search.SortDef
import app.parchment.stores.search.SearchContext

/** Options above this many open in a sheet with a search field, as menus can't hold one. */
private const val MENU_OPTION_LIMIT = 15

/** One removable value the active chips show: [label], and the filter value left without it. */
private data class ActiveValue(val id: String, val label: String, val without: List<String>)

/**
 * The results' controls, like the web's `SearchFilterChips`: Sort, This area or Near me, Hours and Filters as one scrolling
 * row of Material chips, then a scrolling row of removable chips for each active filter with Clear all.
 */
@Composable
fun SearchFilterBar(
    defs: List<FilterDef>,
    filters: FilterValues,
    sorts: List<SortDef>,
    sortBy: String,
    context: SearchContext,
    hasLocation: Boolean,
    hoursLabel: String?,
    onFilter: (String, List<String>) -> Unit,
    onSort: (String) -> Unit,
    onContext: (SearchContext) -> Unit,
    onHours: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = rememberTranslate()
    val menuDefs = defs.filter { it.id != HOURS_FILTER_ID }
    val active = menuDefs.flatMap { activeValues(it, filters[it.id].orEmpty()) }
    Column(modifier.fillMaxWidth()) {
        ChipRow {
            SortChip(sorts, sortBy, onSort)
            if (hasLocation) {
                val nearby = context == SearchContext.Nearby
                AssistChip(
                    onClick = { onContext(if (nearby) SearchContext.Map else SearchContext.Nearby) },
                    label = { Text(t(if (nearby) "search.context.nearMe" else "search.context.thisArea", emptyMap())) },
                    leadingIcon = { ChipIcon(if (nearby) R.drawable.ic_my_location else R.drawable.ic_map) },
                )
            }
            FilterChip(
                selected = hoursLabel != null,
                onClick = onHours,
                label = { Text(hoursLabel ?: t("search.hours.label", emptyMap())) },
                leadingIcon = { ChipIcon(R.drawable.ic_schedule) },
            )
            if (menuDefs.isNotEmpty()) FiltersChip(menuDefs, filters, active.size, onFilter)
        }
        if (active.isNotEmpty()) ChipRow {
            active.forEach { value ->
                InputChip(
                    selected = false,
                    onClick = { onFilter(value.id, value.without) },
                    label = { Text(value.label) },
                    trailingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.size(InputChipDefaults.IconSize)) },
                )
            }
            TextButton(onClick = onClearAll) { Text(t("search.filters.clearAll", emptyMap())) }
        }
    }
}

/** One row of chips that scrolls sideways, as Google Maps' filter bar does, inset 16 dp at both ends. */
@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun ChipIcon(icon: Int) = Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))

/** A chip per active value: a toggle's label, `Label: option` for a select, each chosen option of a multi-select. */
private fun activeValues(def: FilterDef, value: List<String>): List<ActiveValue> {
    if (value.isEmpty()) return emptyList()
    fun label(option: String) = def.options.firstOrNull { it.value == option }?.label ?: option
    return when (def.type) {
        FilterType.Toggle -> listOf(ActiveValue(def.id, def.label, emptyList()))
        FilterType.Select -> listOf(ActiveValue(def.id, "${def.label}: ${label(value.first())}", emptyList()))
        FilterType.MultiSelect -> value.map { option -> ActiveValue(def.id, label(option), value - option) }
        FilterType.Custom -> emptyList()
    }
}

@Composable
private fun SortChip(sorts: List<SortDef>, sortBy: String, onSort: (String) -> Unit) {
    val t = rememberTranslate()
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(sorts.firstOrNull { it.id == sortBy }?.label ?: t("search.sort.title", emptyMap())) },
            leadingIcon = { ChipIcon(R.drawable.ic_swap_vert) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sorts.forEach { sort ->
                DropdownMenuItem(
                    text = { Text(sort.label) },
                    onClick = {
                        open = false
                        onSort(sort.id)
                    },
                    trailingIcon = { if (sort.id == sortBy) Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                )
            }
        }
    }
}

/** The Filters chip, badged with the number of active values, and its menu with a submenu per filter with options. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FiltersChip(defs: List<FilterDef>, filters: FilterValues, count: Int, onFilter: (String, List<String>) -> Unit) {
    val t = rememberTranslate()
    var open by remember { mutableStateOf(false) }
    var submenu by remember { mutableStateOf<FilterDef?>(null) }
    var sheet by remember { mutableStateOf<FilterDef?>(null) }
    fun pick(def: FilterDef, option: String) {
        val value = filters[def.id].orEmpty()
        onFilter(
            def.id,
            when {
                def.type == FilterType.MultiSelect -> if (option in value) value - option else value + option
                option in value -> emptyList()
                else -> listOf(option)
            },
        )
    }
    Box {
        BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } }) {
            AssistChip(
                onClick = { open = true },
                label = { Text(t("search.filters.title", emptyMap())) },
                leadingIcon = { ChipIcon(R.drawable.ic_tune) },
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = {
                open = false
                submenu = null
            },
        ) {
            val parent = submenu
            if (parent == null) {
                defs.forEach { def ->
                    val value = filters[def.id].orEmpty()
                    DropdownMenuItem(
                        text = { Text(def.label) },
                        leadingIcon = { if (value.isNotEmpty()) Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                        trailingIcon = if (def.type == FilterType.Toggle) null else {
                            { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) }
                        },
                        onClick = {
                            when {
                                def.type == FilterType.Toggle -> onFilter(def.id, if (value.isEmpty()) listOf(FILTER_ON) else emptyList())
                                def.options.size > MENU_OPTION_LIMIT -> {
                                    open = false
                                    sheet = def
                                }
                                else -> submenu = def
                            }
                        },
                    )
                }
            } else {
                DropdownMenuItem(
                    text = { Text(parent.label, style = MaterialTheme.typography.titleSmall) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null) },
                    onClick = { submenu = null },
                )
                HorizontalDivider()
                parent.options.forEach { option -> OptionItem(option, option.value in filters[parent.id].orEmpty()) { pick(parent, option.value) } }
            }
        }
    }
    sheet?.let { def -> OptionSheet(def, filters[def.id].orEmpty(), onPick = { pick(def, it) }, onDismiss = { sheet = null }) }
}

@Composable
private fun OptionItem(option: FilterOption, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(option.label) },
        trailingIcon = { if (selected) Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
        onClick = onClick,
    )
}

/** A long option list in a sheet with a search field, since a menu can't hold one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionSheet(def: FilterDef, value: List<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val query = rememberTextFieldState()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(def.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
        OutlinedTextField(state = query, modifier = Modifier.fillMaxWidth().padding(16.dp), lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine)
        val text = query.text.toString().trim()
        LazyColumn {
            items(def.options.filter { text.isEmpty() || it.label.contains(text, ignoreCase = true) }, key = { it.value }) { option ->
                OptionItem(option, option.value in value) { onPick(option.value) }
            }
        }
    }
}
