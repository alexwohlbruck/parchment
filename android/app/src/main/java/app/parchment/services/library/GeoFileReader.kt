package app.parchment.services.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.parchment.lib.geofile.GeoImportError
import app.parchment.lib.geofile.GeoImportResult
import app.parchment.lib.geofile.MAX_IMPORT_BYTES
import app.parchment.lib.geofile.importGeoBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A picked or opened file read into a feature collection, off the main thread; its name decides the format. */
suspend fun readGeoFile(context: Context, uri: Uri): GeoImportResult = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    var size = -1L
    // A file:// URI has no provider to ask; its name is its path.
    if (uri.scheme == "content") resolver.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }
            c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) }
        }
    }
    if (size > MAX_IMPORT_BYTES) throw GeoImportError("tooLarge")
    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: throw GeoImportError("failed")
    importGeoBytes(bytes, name)
}
