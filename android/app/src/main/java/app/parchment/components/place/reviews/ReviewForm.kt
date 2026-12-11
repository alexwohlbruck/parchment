package app.parchment.components.place.reviews

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.services.place.OwnReview
import app.parchment.services.place.ReviewInput
import kotlin.math.roundToInt

private const val OPINION_LIMIT = 4000
private const val NICKNAME_LIMIT = 80

/** `ReviewForm.vue`: whole stars, an opinion and a nickname; Mangrove stores the stars as 0–100. */
@Composable
fun ReviewForm(
    review: OwnReview?,
    defaultNickname: String?,
    saving: Boolean,
    onSave: (ReviewInput) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    val t = rememberTranslate()
    val focus = LocalFocusManager.current
    var stars by rememberSaveable(review) { mutableIntStateOf(review?.let { (it.rating / 20.0).roundToInt() } ?: 0) }
    var opinion by rememberSaveable(review) { mutableStateOf(review?.opinion.orEmpty()) }
    var nickname by rememberSaveable(review) { mutableStateOf(review?.nickname ?: defaultNickname.orEmpty()) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StarPicker(stars) { stars = it }
        OutlinedTextField(
            opinion,
            { opinion = it.take(OPINION_LIMIT) },
            Modifier.fillMaxWidth(),
            label = { Text(t("place.reviews.form.opinion")) },
            minLines = 3,
            maxLines = 10,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        OutlinedTextField(
            nickname,
            { nickname = it.take(NICKNAME_LIMIT) },
            Modifier.fillMaxWidth(),
            label = { Text(t("place.reviews.form.nickname")) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        )
        Text(t("place.reviews.form.publicNotice"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    focus.clearFocus()
                    onSave(ReviewInput(stars * 20, opinion, nickname))
                },
                enabled = stars > 0 && !saving,
            ) { Text(t(if (review == null) "place.reviews.form.post" else "place.reviews.form.update")) }
            TextButton(onClick = onCancel) { Text(t("general.cancel")) }
            Spacer(Modifier.weight(1f))
            if (review != null) {
                TextButton(
                    onClick = { confirmingDelete = true },
                    enabled = !saving,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(t("place.reviews.form.delete")) }
            }
        }
    }
    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text(t("place.reviews.form.delete")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingDelete = false
                        onDelete()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(t("place.reviews.form.delete")) }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text(t("general.cancel")) } },
        )
    }
}

/** Five stars as a radio group, so TalkBack reads one choice of five. */
@Composable
private fun StarPicker(stars: Int, onPick: (Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(Modifier.offset(x = (-12).dp).selectableGroup()) {
        for (star in 1..5) {
            val filled = star <= stars
            Box(
                Modifier
                    .size(48.dp)
                    .selectable(selected = star == stars, role = Role.RadioButton) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onPick(star)
                    }
                    .semantics { contentDescription = "$star / 5" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (filled) R.drawable.ic_star else R.drawable.ic_star_outline),
                    contentDescription = null,
                    tint = if (filled) starColor else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}
