package app.parchment.services.guidance

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.graphics.drawable.Icon
import android.util.Rational
import app.parchment.R
import app.parchment.lib.i18n.Translate

/** Picture-in-picture while guiding: entered on its own when the user leaves, with End and Mute. */
object GuidancePip {
    private val ASPECT = Rational(16, 9)

    fun params(context: Context, enabled: Boolean, muted: Boolean, t: Translate): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder().setAspectRatio(ASPECT).setAutoEnterEnabled(enabled).setSeamlessResizeEnabled(false)
        if (!enabled) return builder.setActions(emptyList()).build()
        val mute = t(if (muted) "guidance.background.unmute" else "guidance.background.mute", emptyMap())
        val end = t("guidance.exitShort", emptyMap())
        return builder.setActions(
            listOf(
                RemoteAction(Icon.createWithResource(context, if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume_up), mute, mute,
                    PendingIntent.getService(context, 3, GuidanceService.muteIntent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)),
                RemoteAction(Icon.createWithResource(context, R.drawable.ic_close), end, end,
                    PendingIntent.getService(context, 4, GuidanceService.endIntent(context), PendingIntent.FLAG_IMMUTABLE)),
            ),
        ).build()
    }
}
