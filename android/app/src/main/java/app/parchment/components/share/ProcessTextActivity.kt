package app.parchment.components.share

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import app.parchment.services.platform.PlatformIntents

/** *Search in Parchment* in other apps' text selection menus: hands the text to the app and gets out of the way. */
class ProcessTextActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.let { startActivity(PlatformIntents.searchSelection(this, it.toString())) }
        finish()
    }
}
