package app.parchment.services.platform

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.parchment.ParchmentApp
import app.parchment.R

/**
 * The *Directions home* Quick Settings tile (23e). It runs only when the shade shows it or it's tapped. Without a Home
 * (or any frequent) it's inactive and says to save one.
 */
class DirectionsHomeTile : TileService() {
    private val container get() = (application as ParchmentApp).container

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val home = container.platformSnapshot.snapshot.value.home
        tile.label = container.strings.t("platform.shortcuts.directionsHome")
        tile.subtitle = home?.label ?: container.strings.t("platform.widget.noPlaces")
        tile.state = if (home != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.icon = Icon.createWithResource(this, R.drawable.maki_home)
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intent = PlatformIntents.directionsHome(this)
        val open = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
        if (isLocked) unlockAndRun(open) else open()
    }

    companion object {
        /** Asks the system to redraw the tile, as after Home is set or the user signs out. */
        fun refresh(context: Context) = TileService.requestListeningState(context, ComponentName(context, DirectionsHomeTile::class.java))
    }
}
