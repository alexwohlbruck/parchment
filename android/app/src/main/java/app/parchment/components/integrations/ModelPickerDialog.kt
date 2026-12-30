package app.parchment.components.integrations

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.clickable
import app.parchment.R
import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.integrations.LanguageModelOption
import app.parchment.lib.integrations.ModelPicker
import java.text.NumberFormat

/** `SearchPicker.vue` for Ask's model: recommended models, then OpenRouter's by lab, searchable, or any typed id. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerDialog(
    selected: String,
    models: List<LanguageModelOption>,
    loading: Boolean,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val t = rememberTranslate()
    var query by remember { mutableStateOf("") }
    val groups = ModelPicker.groups(models, selected, query)
    val custom = ModelPicker.custom(query, selected, models)

    fun choose(id: String) {
        onSelect(id)
        onDismiss()
    }

    fun detail(option: ModelPicker.Option, lab: Boolean): String? {
        val price = option.inputPrice?.let {
            if (it > 0) t("settings.integrations.fields.model.price", mapOf("price" to NumberFormat.getInstance().apply { maximumFractionDigits = 2 }.format(it)))
            else t("settings.integrations.fields.model.free")
        }
        return listOfNotNull(option.provider.takeIf { lab }, price).joinToString(" · ").ifEmpty { null }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PageScaffold(
            topBar = {
                PageTopAppBar(
                    title = { Text(t("settings.integrations.fields.model.label")) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = t("general.back"))
                        }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(t("settings.integrations.fields.model.search")) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
                LazyColumn(Modifier.fillMaxSize()) {
                    custom?.let { id ->
                        item(key = "custom") {
                            ListItem(
                                headlineContent = { Text(t("settings.integrations.fields.model.custom", mapOf("id" to id))) },
                                modifier = Modifier.clickable { choose(id) },
                            )
                        }
                    }
                    groups.forEach { group ->
                        val lab = group.heading == ModelPicker.Heading.Recommended
                        item(key = "heading-${group.heading}") {
                            Text(
                                when (val heading = group.heading) {
                                    ModelPicker.Heading.Recommended -> t("settings.integrations.fields.model.recommended")
                                    is ModelPicker.Heading.Lab -> heading.name
                                    ModelPicker.Heading.Other -> t("settings.integrations.fields.model.other")
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                            )
                        }
                        items(group.options, key = { "${group.heading}-${it.id}" }) { option ->
                            ListItem(
                                headlineContent = { Text(option.name) },
                                leadingContent = {
                                    Icon(
                                        painterResource(R.drawable.ic_check), contentDescription = null,
                                        modifier = Modifier.alpha(if (option.id == selected) 1f else 0f),
                                    )
                                },
                                trailingContent = detail(option, lab)?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
                                modifier = Modifier.clickable { choose(option.id) },
                            )
                        }
                    }
                    if (loading) item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    } else if (groups.isEmpty() && custom == null) item(key = "empty") {
                        Text(
                            t("settings.integrations.fields.model.empty"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                        )
                    }
                }
            }
        }
    }
}
