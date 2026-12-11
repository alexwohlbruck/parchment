package app.parchment.components.profile

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.Avatar
import app.parchment.lib.profile.SourceRect
import kotlinx.coroutines.launch

/**
 * The user's photo with its menu, like the web's `AvatarPicker`: Change or Remove when there is one,
 * a tonal camera button when there isn't. [onUnreadable] reports a picked file that isn't an image.
 */
@Composable
fun AvatarPicker(
    picture: String?,
    initials: String?,
    busy: Boolean,
    onUpload: (Bitmap, SourceRect) -> Unit,
    onRemove: () -> Unit,
    onUnreadable: () -> Unit,
    size: Dp = AVATAR_SIZE,
    initiallyOpen: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(initiallyOpen) }
    var picked by remember { mutableStateOf<Bitmap?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { decodeAvatarSource(context, uri)?.let { picked = it } ?: onUnreadable() }
    }
    val pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    if (picture == null) {
        val label = stringResource(R.string.profilePhoto__add)
        FilledTonalIconButton(onClick = pick, enabled = !busy, modifier = Modifier.size(size).semantics { contentDescription = label }) {
            Icon(painterResource(R.drawable.ic_photo_camera), contentDescription = null, modifier = Modifier.size(size * 0.4f))
        }
    } else {
        val label = stringResource(R.string.profilePhoto__edit)
        Box {
            Avatar(
                picture, initials, size = size,
                modifier = Modifier
                    .clip(CircleShape)
                    .alpha(if (busy) BUSY_ALPHA else 1f)
                    .clickable(enabled = !busy) { menuOpen = true }
                    .semantics { contentDescription = label },
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.profilePhoto__change)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_photo_camera), contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        pick()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.profilePhoto__remove), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menuOpen = false
                        onRemove()
                    },
                )
            }
        }
    }

    picked?.let { image ->
        AvatarCropDialog(
            image,
            onUse = { rect ->
                picked = null
                onUpload(image, rect)
            },
            onDismiss = { picked = null },
        )
    }
}

private val AVATAR_SIZE = 64.dp
private const val BUSY_ALPHA = 0.5f
