package app.parchment.services.contacts

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import androidx.activity.result.contract.ActivityResultContract
import app.parchment.lib.contacts.contactAddressLine
import app.parchment.lib.contacts.formattedAddressLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ContactAddress(val name: String, val address: String)

/** The system's contact picker limited to postal addresses; the result carries a one-time read grant, so no permission. */
class PickContactAddress : ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(context: Context, input: Unit) = Intent(Intent.ACTION_PICK, StructuredPostal.CONTENT_URI)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data.takeIf { resultCode == Activity.RESULT_OK }
}

suspend fun readContactAddress(context: Context, uri: Uri): ContactAddress? = withContext(Dispatchers.IO) {
    val columns = arrayOf(
        StructuredPostal.DISPLAY_NAME, StructuredPostal.STREET, StructuredPostal.CITY, StructuredPostal.REGION,
        StructuredPostal.POSTCODE, StructuredPostal.COUNTRY, StructuredPostal.FORMATTED_ADDRESS,
    )
    runCatching {
        context.contentResolver.query(uri, columns, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            fun text(i: Int) = c.getString(i)
            val line = contactAddressLine(text(1), text(2), text(3), text(4), text(5)) ?: formattedAddressLine(text(6))
            line?.let { ContactAddress(text(0).orEmpty(), it) }
        }
    }.getOrNull()
}
