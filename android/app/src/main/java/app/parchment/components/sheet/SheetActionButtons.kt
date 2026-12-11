package app.parchment.components.sheet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R

/** Space a sheet header leaves at its end for these buttons. */
val SHEET_ACTIONS_INSET = 104.dp

/** The content sheet's back and close buttons. Back shows only when it lands on another content view. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SheetActionButtons(
    canGoBack: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val size = IconButtonDefaults.extraSmallContainerSize()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AnimatedVisibility(canGoBack, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            FilledTonalIconButton(onClick = onBack, modifier = Modifier.size(size), shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.general__back), Modifier.size(20.dp))
            }
        }
        FilledTonalIconButton(onClick = onClose, modifier = Modifier.size(size), shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.general__close), Modifier.size(20.dp))
        }
    }
}

/** The content sheet's Back (when another view is under this one) and Close as standard icon buttons, for a view's own header. */
@Composable
fun SheetHeaderControls() {
    val controls = LocalSheetControls.current
    Row {
        if (controls.canGoBack) IconButton(onClick = controls.onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.general__back))
        }
        IconButton(onClick = controls.onClose) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.general__close))
        }
    }
}
