package app.parchment.components.sheet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R

/** Space a sheet header leaves at its end for these buttons. */
val SHEET_ACTIONS_INSET = 104.dp

/** The content sheet's back and close, floating at its top end for a view that doesn't draw them in its header. */
@Composable
fun SheetActionButtons(
    canGoBack: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier) {
        AnimatedVisibility(canGoBack, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) { SheetBackButton(onBack) }
        SheetCloseButton(onClose)
    }
}

/** The content sheet's Back (when another view is under this one) and Close, for a view's own header. */
@Composable
fun SheetHeaderControls() {
    val controls = LocalSheetControls.current
    Row {
        if (controls.canGoBack) SheetBackButton(controls.onBack)
        SheetCloseButton(controls.onClose)
    }
}

@Composable
fun SheetBackButton(onClick: () -> Unit) = IconButton(onClick = onClick) {
    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.general__back))
}

@Composable
fun SheetCloseButton(onClick: () -> Unit) = IconButton(onClick = onClick) {
    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.general__close))
}
