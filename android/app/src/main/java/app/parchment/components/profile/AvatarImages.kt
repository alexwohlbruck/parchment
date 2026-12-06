package app.parchment.components.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import app.parchment.lib.profile.SourceRect
import app.parchment.lib.profile.outputSize
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Largest side kept in memory while cropping; the crop itself is at most 512 px. */
private const val DECODE_MAX_SIDE = 2048
private const val JPEG_QUALITY = 92

/** The picked image, upright and downsampled to fit [DECODE_MAX_SIDE]; null when it can't be decoded. */
suspend fun decodeAvatarSource(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val side = max(info.size.width, info.size.height)
            if (side > DECODE_MAX_SIDE) {
                val scale = DECODE_MAX_SIDE.toDouble() / side
                decoder.setTargetSize((info.size.width * scale).roundToInt(), (info.size.height * scale).roundToInt())
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull()
}

/** The square [rect] of [source], at most 512 px, as JPEG at 0.92. */
suspend fun encodeAvatar(source: Bitmap, rect: SourceRect): ByteArray = withContext(Dispatchers.Default) {
    val x = rect.x.roundToInt().coerceIn(0, source.width - 1)
    val y = rect.y.roundToInt().coerceIn(0, source.height - 1)
    val side = rect.size.roundToInt().coerceAtMost(minOf(source.width - x, source.height - y)).coerceAtLeast(1)
    val cropped = Bitmap.createBitmap(source, x, y, side, side)
    val out = outputSize(side.toDouble()).roundToInt()
    val scaled = if (out == side) cropped else Bitmap.createScaledBitmap(cropped, out, out, true)
    ByteArrayOutputStream().use { stream ->
        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
        stream.toByteArray()
    }
}
