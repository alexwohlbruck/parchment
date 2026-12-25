package app.parchment.components.quickedit

import app.parchment.components.ui.groupedContainer
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.ui.insetContainer
import app.parchment.components.ui.LogoTile
import app.parchment.components.ui.WarningColor
import app.parchment.components.ui.PositiveColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.t
import app.parchment.lib.quickedit.FieldGroups
import app.parchment.lib.quickedit.FieldWidget
import app.parchment.lib.quickedit.TagEdits
import app.parchment.lib.quickedit.TagUpgrades
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.osmExpandValue
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.BrandChoice
import app.parchment.types.Coordinates
import app.parchment.types.DuplicateCandidate
import app.parchment.types.EditablePreset
import app.parchment.types.FieldDefinition
import app.parchment.types.NsiBrand
import app.parchment.types.PresetSearchResults
import app.parchment.types.PresetSummary
import app.parchment.types.TagChange
import app.parchment.types.TagUpgrade
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

/** The feature's tags as the form edits them; null removes a tag. */
typealias TagWriter = (key: String, value: String?) -> Unit

/** `QuickEditHeader.vue`: the place type's icon (a chain's logo when it's one), the title, and what goes under it. */
@Composable
fun QuickEditHeader(title: String, preset: PresetSummary?, brandLogo: String?, caption: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            brandLogo != null -> BrandLogo(brandLogo, title)
            preset != null -> PresetIcon(preset)
            else -> Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_edit), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            caption()
        }
    }
}

/** `PresetIcon.vue`: the app's POI icon for a place type, in its category colour. */
@Composable
fun PresetIcon(preset: PresetSummary, size: ItemIconSize = ItemIconSize.Sm) {
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    ItemIcon(
        icon = preset.iconName ?: "MapPin",
        iconPack = if (preset.iconPack == "maki") IconPack.Maki else IconPack.Lucide,
        customColor = palette.colorFor(preset.iconCategory, LocalDarkTheme.current),
        size = size,
        variant = ItemIconVariant.Solid,
        shape = ItemIconShape.Circle,
    )
}

/** `BrandLogo.vue`: a chain's logo, or its initial while there's none. */
@Composable
fun BrandLogo(url: String?, name: String) {
    val initial = @Composable {
        Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.insetContainer), contentAlignment = Alignment.Center) {
            Text(name.take(1).uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (url == null) initial() else LogoTile(url, 32.dp, shape = CircleShape, fallback = initial)
}

/** `PresetPicker.vue`: search place types from two letters, with chains below them. */
@Composable
fun PresetPicker(geometry: String?, onSelect: (PresetSummary) -> Unit, onSelectBrand: (BrandChoice) -> Unit) {
    val service = LocalAppContainer.current.quickEditService
    val launchQuery = LocalLaunchOptions.current.osmExpandValue("query").orEmpty()
    var query by rememberSaveable { mutableStateOf(launchQuery) }
    var results by remember { mutableStateOf(PresetSearchResults()) }
    var searching by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val q = query.trim()
    LaunchedEffect(Unit) { if (launchQuery.isEmpty()) runCatching { focus.requestFocus() } }
    LaunchedEffect(q) {
        if (q.length < 2) return@LaunchedEffect run { results = PresetSearchResults() }
        delay(200)
        searching = true
        try {
            runCatching { service.searchPresets(q, geometry) }.getOrNull()?.let { results = it }
        } finally {
            searching = false
        }
    }
    Column {
        OutlinedTextField(
            query, { query = it },
            Modifier.fillMaxWidth().focusRequester(focus),
            placeholder = { Text(t("quickEdit.presetSearchPlaceholder")) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = if (searching) ({ CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }) else null,
            singleLine = true,
            shape = CircleShape,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        if (q.length < 2) return@Column
        results.results.forEach { preset ->
            CompactListRow(
                headline = { Text(preset.name) },
                supporting = {
                    Text(
                        preset.tags.toSortedMap().entries.joinToString(" ") { "${it.key}=${it.value}" },
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leading = { PresetIcon(preset) },
                onClick = { onSelect(preset) },
                startPadding = 0.dp,
            )
        }
        if (results.brands.isNotEmpty()) {
            Text(t("quickEdit.brand.chainsHeading"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            results.brands.forEach { choice ->
                CompactListRow(
                    headline = { Text(choice.brand.name) },
                    supporting = { Text(choice.preset.name, style = MaterialTheme.typography.labelMedium) },
                    leading = { BrandLogo(choice.brand.logoUrl, choice.brand.name) },
                    onClick = { onSelectBrand(choice) },
                    startPadding = 0.dp,
                )
            }
        } else if (results.results.isEmpty() && !searching) {
            Text(t("quickEdit.presetSearchEmpty"), Modifier.fillMaxWidth().padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private val SECTION_ICONS = mapOf(
    FieldGroups.SectionId.Features to "ListChecks",
    FieldGroups.SectionId.Hours to "Clock",
    FieldGroups.SectionId.Address to "MapPin",
    FieldGroups.SectionId.Contact to "Phone",
    FieldGroups.SectionId.More to "Ellipsis",
)

/** `QuickEditForm.vue`: the preset's fields in sections (Details open, the rest collapsed with what they hold), every tag, a change note and the button. */
@Composable
fun QuickEditForm(
    preset: EditablePreset?,
    tags: Map<String, String>,
    point: Coordinates?,
    sandbox: String?,
    submitLabel: String,
    submitting: Boolean,
    set: TagWriter,
    brandApplied: (NsiBrand) -> Unit = {},
    submit: (String) -> Unit,
) {
    val service = LocalAppContainer.current.quickEditService
    val sections = FieldGroups.group(preset?.fields.orEmpty(), tags)
    var latestUpgrade by remember { mutableStateOf<TagUpgrade?>(null) }
    var ignoredUpgrades by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(tags) {
        if (tags.isEmpty()) return@LaunchedEffect run { latestUpgrade = null }
        delay(400)
        runCatching { service.tagUpgrades(tags) }.getOrNull()?.let { latestUpgrade = it }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TagUpgrades.shown(latestUpgrade, ignoredUpgrades)?.let { upgrade ->
            TagUpgradeCard(
                upgrade,
                apply = {
                    upgrade.changes.forEach { set(it.key, it.to) }
                    upgrade.brand?.let(brandApplied)
                },
                decline = { upgrade.brand?.wikidata?.let { set("not:brand:wikidata", TagUpgrades.declining(it, tags)) } },
                ignore = { ignoredUpgrades = ignoredUpgrades + TagUpgrades.signature(upgrade) },
            )
        }
        sections.firstOrNull { it.id == FieldGroups.SectionId.Basics }?.let { basics ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { basics.fields.forEach { TagField(it, tags, set) } }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        sections.filter { it.id != FieldGroups.SectionId.Basics }.forEach { section ->
            FormSection(section.id.key, t(section.id.titleKey), SECTION_ICONS[section.id] ?: "List", FieldGroups.preview(section, tags), section.filled) {
                if (section.id == FieldGroups.SectionId.Features) {
                    FeatureChips(section.fields, tags, set)
                } else {
                    section.fields.forEach { TagField(it, tags, set, point) }
                }
            }
        }
        FormSection("all", t("quickEdit.allTags"), "Tag", "", tags.size) { RawTagEditor(tags, set) }
        SubmitSection(sandbox, submitLabel, "Send", submitting, enabled = tags.isNotEmpty(), submit)
    }
}

/** `FormSection.vue`: icon, title and, while closed, what's inside or how many; tapping opens it. */
@Composable
fun FormSection(id: String, title: String, icon: String, preview: String, filled: Int, content: @Composable () -> Unit) {
    val launchOpen = id in LocalLaunchOptions.current.osmExpand
    var open by rememberSaveable(id) { mutableStateOf(launchOpen) }
    Column {
        CompactListRow(
            headline = { Text(title) },
            supporting = if (!open && preview.isNotEmpty()) ({ Text(preview, maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
            leading = { LucideIcon(icon, 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!open && preview.isEmpty() && filled > 0) Text("$filled", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LucideIcon(if (open) "ChevronUp" else "ChevronDown", 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            onClick = { open = !open },
            startPadding = 0.dp,
        )
        if (open) Column(Modifier.padding(start = 36.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

/** `TagFieldRow.vue`: one schema field with the control its type calls for. */
@Composable
fun TagField(field: FieldDefinition, tags: Map<String, String>, set: TagWriter, point: Coordinates? = null) {
    val widget = FieldWidget.of(field)
    val key = FieldWidget.activeKey(field, tags)
    val value = tags[key].orEmpty()
    when (widget) {
        FieldWidget.Combo -> ComboField(field, value) { set(key, it) }
        FieldWidget.Multi -> MultiField(field, FieldWidget.multiValues(value)) { set(key, it.takeIf { v -> v.isNotEmpty() }?.joinToString(";")) }
        FieldWidget.MultiPrefix -> MultiField(field, FieldWidget.prefixValues(field, tags)) { values ->
            FieldWidget.prefixWrites(field, tags, values).forEach { (k, v) -> set(k, v) }
        }
        FieldWidget.Address -> AddressField(tags, point, set)
        FieldWidget.Hours -> TagTextField(field.label, t("quickEdit.hours.rawPlaceholder"), value, KeyboardType.Ascii) { set(key, it) }
        FieldWidget.Textarea -> TagTextField(field.label, field.placeholder, value, KeyboardType.Text, lines = 2) { set(key, it) }
        else -> TagTextField(field.label, field.placeholder, value, keyboardOf(widget)) { set(key, it) }
    }
}

private fun keyboardOf(widget: FieldWidget) = when (widget) {
    FieldWidget.Number -> KeyboardType.Decimal
    FieldWidget.Tel -> KeyboardType.Phone
    FieldWidget.Url -> KeyboardType.Uri
    FieldWidget.Email -> KeyboardType.Email
    else -> KeyboardType.Text
}

@Composable
private fun TagTextField(label: String, placeholder: String?, value: String, keyboard: KeyboardType, lines: Int = 1, commit: (String?) -> Unit) {
    OutlinedTextField(
        value, { commit(it.ifEmpty { null }) },
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = lines == 1,
        minLines = lines,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}

/** `ComboField.vue`: the options as a menu, the value shown by its label. */
@Composable
private fun ComboField(field: FieldDefinition, value: String, commit: (String?) -> Unit) {
    val options = field.optionList
    var open by remember { mutableStateOf(false) }
    val shown = options.firstOrNull { it.value == value }?.label ?: value
    Box {
        OutlinedTextField(
            shown, {},
            Modifier.fillMaxWidth(),
            label = { Text(field.label) },
            placeholder = field.placeholder?.let { { Text(it) } },
            readOnly = true,
            singleLine = true,
            trailingIcon = { LucideIcon("ChevronsUpDown", 18.dp) },
        )
        Box(Modifier.matchParentSize().clickable { open = true })
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(text = { Text(field.placeholder ?: "–", color = MaterialTheme.colorScheme.onSurfaceVariant) }, onClick = { open = false; commit(null) })
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    trailingIcon = if (option.value == value) ({ LucideIcon("Check", 18.dp) }) else null,
                    onClick = { open = false; commit(option.value) },
                )
            }
        }
    }
}

/** `MultiValueField.vue`: the chosen options as chips, the rest offered in a menu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiField(field: FieldDefinition, selected: List<String>, commit: (List<String>) -> Unit) {
    val options = field.optionList
    var open by remember { mutableStateOf(false) }
    Column {
        Text(field.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            selected.forEach { value ->
                FilterChip(
                    selected = true,
                    onClick = { commit(selected - value) },
                    label = { Text(options.firstOrNull { it.value == value }?.label ?: value) },
                    trailingIcon = { LucideIcon("X", 14.dp) },
                )
            }
            Box {
                FilterChip(selected = false, onClick = { open = true }, label = { Text(t("general.add")) }, leadingIcon = { LucideIcon("Plus", 14.dp) })
                DropdownMenu(open, { open = false }, Modifier.heightIn(max = 360.dp)) {
                    options.filter { it.value !in selected }.forEach { option ->
                        DropdownMenuItem(text = { Text(option.label) }, onClick = { commit(selected + option.value) })
                    }
                }
            }
        }
    }
}

/** `FeatureChips.vue`: yes/no fields as chips that cycle unset, yes, no. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeatureChips(fields: List<FieldDefinition>, tags: Map<String, String>, set: TagWriter) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        fields.forEach { field ->
            val value = tags[field.key]
            FilterChip(
                selected = value == "yes",
                onClick = { set(field.key, FieldWidget.nextCheck(value)) },
                label = { Text(field.label, textDecoration = if (value == "no") TextDecoration.LineThrough else null) },
                leadingIcon = when (value) {
                    "yes" -> ({ LucideIcon("Check", 16.dp) })
                    "no" -> ({ LucideIcon("X", 16.dp) })
                    else -> null
                },
                colors = if (value == "no") FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest) else FilterChipDefaults.filterChipColors(),
                border = if (value == null) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            )
        }
    }
}

/** `RawTagEditor.vue`: every tag as `key = value`, edited in place, with remove, and a blank row to add one. */
@Composable
fun RawTagEditor(tags: Map<String, String>, set: TagWriter) {
    var newKey by remember { mutableStateOf("") }
    var newValue by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        tags.toSortedMap().forEach { (key, value) ->
            var keyText by remember(key) { mutableStateOf(key) }
            TagPairRow(
                keyText, { keyText = it }, value, { set(key, it) },
                onKeyDone = {
                    val next = keyText.trim()
                    if (next.isNotEmpty() && next != key) { set(key, null); set(next, value) } else keyText = key
                },
            ) {
                IconButton(onClick = { set(key, null) }) { LucideIcon("CircleMinus", 20.dp, tint = MaterialTheme.colorScheme.error) }
            }
        }
        val add = {
            val key = newKey.trim()
            if (key.isNotEmpty()) {
                set(key, newValue.trim())
                newKey = ""
                newValue = ""
            }
        }
        TagPairRow(newKey, { newKey = it }, newValue, { newValue = it.orEmpty() }, onKeyDone = {}, placeholders = true) {
            IconButton(onClick = add, enabled = newKey.isNotBlank()) { LucideIcon("CirclePlus", 20.dp, tint = MaterialTheme.colorScheme.primary) }
        }
    }
}

@Composable
private fun TagPairRow(
    key: String,
    onKey: (String) -> Unit,
    value: String,
    onValue: (String?) -> Unit,
    onKeyDone: () -> Unit,
    placeholders: Boolean = false,
    action: @Composable () -> Unit,
) {
    val mono = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
    var keyFocused by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            key, onKey,
            Modifier.weight(1f).onFocusChanged {
                if (keyFocused && !it.isFocused) onKeyDone()
                keyFocused = it.isFocused
            },
            textStyle = mono, singleLine = true,
            placeholder = if (placeholders) ({ Text(t("quickEdit.rawKey"), style = mono) }) else null,
        )
        Text("=", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value, { onValue(it) }, Modifier.weight(1f),
            textStyle = mono, singleLine = true,
            placeholder = if (placeholders) ({ Text(t("quickEdit.rawValue"), style = mono) }) else null,
        )
        action()
    }
}

/** `DuplicateList.vue`: places like this one already nearby, each with a way to edit it instead. */
@Composable
fun DuplicateList(candidates: List<DuplicateCandidate>, edit: (DuplicateCandidate) -> Unit) {
    Card(Modifier.fillMaxWidth(), border = BorderStroke(1.dp, WarningColor.copy(alpha = 0.5f)), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = WarningColor, modifier = Modifier.size(18.dp))
                Text(t("quickEdit.duplicatesTitle"), style = MaterialTheme.typography.titleSmall)
            }
            Text(t("quickEdit.duplicatesHint"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            candidates.forEach { candidate ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${candidate.name ?: candidate.placeType ?: candidate.osm} · ${candidate.distanceM.toInt()} m",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = { edit(candidate) }) {
                        Icon(painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(t("quickEdit.editThisInstead"), Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}

/** `ClosedForm.vue`: what closing the business changes, a change note, and the button. */
@Composable
fun ClosedForm(name: String, tags: Map<String, String>, closedTags: Map<String, String>, sandbox: String?, submitting: Boolean, replaced: () -> Unit, submit: (String) -> Unit) {
    val diff = TagEdits.diff(tags, closedTags)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t("quickEdit.closed.title", mapOf("name" to name)), style = MaterialTheme.typography.titleSmall)
        Text(t("quickEdit.closed.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = replaced, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(t("quickEdit.closed.replaced")) }
        FormSection("changes", t("quickEdit.closed.tagChanges"), "Tag", "", diff.size) { diff.forEach { TagChangeRow(it) } }
        SubmitSection(sandbox, t("quickEdit.closed.submit"), "DoorClosed", submitting, enabled = true, submit)
    }
}

/** `TagDiff.vue`'s row: removed values struck through, then what replaces them. */
@Composable
fun TagChangeRow(change: TagChange) {
    val style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${change.key}:", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        change.from?.let { Text(it, style = style, textDecoration = TextDecoration.LineThrough, color = if (change.to == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
        if (change.from != null && change.to != null) Text("→", style = style, color = MaterialTheme.colorScheme.outline)
        change.to?.let { Text(it, style = style, color = PositiveColor) }
    }
}

/** The change note, the sandbox notice, and the one button that sends the edit. */
@Composable
fun SubmitSection(sandbox: String?, label: String, icon: String, submitting: Boolean, enabled: Boolean, submit: (String) -> Unit) {
    var comment by rememberSaveable { mutableStateOf("") }
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(comment, { comment = it }, Modifier.fillMaxWidth(), placeholder = { Text(t("quickEdit.commentPlaceholder")) }, maxLines = 3)
        sandbox?.let {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LucideIcon("FlaskConical", 14.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(t("quickEdit.sandboxNotice", mapOf("server" to it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Button(onClick = { submit(comment.trim()) }, enabled = enabled && !submitting, modifier = Modifier.fillMaxWidth()) {
            if (submitting) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                LucideIcon(icon, 18.dp)
                Text(label, Modifier.padding(start = 8.dp))
            }
        }
    }
}
