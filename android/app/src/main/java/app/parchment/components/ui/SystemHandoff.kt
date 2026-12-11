package app.parchment.components.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent

/** Opens a web page in the in-app browser (a Custom Tab). */
fun openInAppBrowser(context: Context, url: String) = CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))

/** Hands a link to the system, so an app that claims it (Google Maps, say) opens instead of the browser. */
fun openExternally(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        openInAppBrowser(context, url)
    }
}

/** Puts [text] on the clipboard; before Android 13, which confirms copies itself, a toast says [message]. */
fun copyText(context: Context, text: String, message: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(message, text))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

/** The system share sheet for a link; a cancel is silent. */
fun shareLink(context: Context, url: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_TITLE, title)
    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Writes [text] to the cache as [fileName] and opens the share sheet for it, so it can go to Files, Drive or another app. */
fun shareFile(context: Context, fileName: String, mime: String, text: String) {
    val dir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
    val file = java.io.File(dir, fileName).apply { writeText(text) }
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, fileName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
