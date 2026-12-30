package app.parchment.services.identity

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import app.parchment.BuildConfig

/** A debug launch's `fixture-seed`, kept across processes so Android Auto, started without the phone, opens the same library. */
object FixtureSeed {
    private const val PREFS = "debug-fixture-seed"
    private const val KEY = "seed"

    fun save(context: Context, seed: ByteArray) {
        if (BuildConfig.DEBUG) prefs(context).edit { putString(KEY, Base64.encodeToString(seed, Base64.NO_WRAP)) }
    }

    fun load(context: Context): ByteArray? =
        if (BuildConfig.DEBUG) prefs(context).getString(KEY, null)?.let { Base64.decode(it, Base64.NO_WRAP) } else null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
