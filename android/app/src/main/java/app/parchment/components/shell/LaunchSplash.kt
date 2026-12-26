package app.parchment.components.shell

import android.animation.ValueAnimator
import android.os.Handler
import android.os.Looper
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider

/** Holds the system splash until the map has drawn its style, then fades it out with the mark easing forward. */
object LaunchSplash {
    /** After the first styled frame, how long tiles get to finish before the map shows part-drawn. */
    private const val TILE_WAIT_MS = 1_000L
    /** Lets the splash go even if the map never draws. */
    private const val HARD_CAP_MS = 8_000L
    private const val EXIT_MS = 350L
    private const val EXIT_SCALE = 1.15f
    private val emphasizedDecelerate = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

    private val main = Handler(Looper.getMainLooper())
    private val releaseNow = Runnable { release() }
    private var held = false
    private var waitingForTiles = false
    private val afterwards = mutableListOf<() -> Unit>()
    private var fades = true

    /** Runs [action] once the app can be seen: now, or when the splash lets go. */
    fun whenReleased(action: () -> Unit) {
        if (held) afterwards += action else action()
    }

    /** Call before `super.onCreate`. A recreated activity shows no splash, so nothing is held then. */
    fun install(activity: ComponentActivity, fresh: Boolean) {
        val splash = activity.installSplashScreen()
        held = fresh
        fades = true
        waitingForTiles = false
        main.removeCallbacks(releaseNow)
        if (!fresh) return
        main.postDelayed(releaseNow, HARD_CAP_MS)
        splash.setKeepOnScreenCondition { held }
        splash.setOnExitAnimationListener(::exit)
    }

    /** Lets go once the map is fully drawn, or a moment after its first styled frame when tiles are slow. */
    fun mapDrew(fullyRendered: Boolean) {
        if (!held) return
        if (fullyRendered) return release()
        if (waitingForTiles) return
        waitingForTiles = true
        main.postDelayed(releaseNow, TILE_WAIT_MS)
    }

    /** The map takes touches already, so the splash goes at once instead of fading over it. */
    fun mapAnswers() {
        fades = false
        release()
    }

    fun release() {
        if (!held) return
        held = false
        main.removeCallbacks(releaseNow)
        LaunchTiming.mark("splash released")
        val waiting = afterwards.toList()
        afterwards.clear()
        waiting.forEach { main.postDelayed(it, EXIT_MS) }
    }

    private fun exit(provider: SplashScreenViewProvider) {
        if (!fades || !ValueAnimator.areAnimatorsEnabled()) return provider.remove()
        provider.iconView.animate().scaleX(EXIT_SCALE).scaleY(EXIT_SCALE)
            .setDuration(EXIT_MS).setInterpolator(emphasizedDecelerate).start()
        provider.view.animate().alpha(0f)
            .setDuration(EXIT_MS).setInterpolator(emphasizedDecelerate).withEndAction(provider::remove).start()
    }
}
