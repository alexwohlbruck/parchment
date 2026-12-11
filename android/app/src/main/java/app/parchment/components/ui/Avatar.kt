package app.parchment.components.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.R
import coil3.compose.AsyncImage

/** A person's picture, else their initials, else a generic account icon. */
@Composable
fun Avatar(
    picture: String?,
    initials: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val colors = MaterialTheme.colorScheme
    val filled = picture != null || !initials.isNullOrEmpty()
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(colors.primaryContainer) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        when {
            picture != null -> AsyncImage(
                model = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
            !initials.isNullOrEmpty() -> Text(
                initials.uppercase(),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = (size.value * 0.38f).sp),
                color = colors.onPrimaryContainer,
            )
            else -> Icon(
                painterResource(R.drawable.ic_account_circle),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(size),
            )
        }
    }
}
