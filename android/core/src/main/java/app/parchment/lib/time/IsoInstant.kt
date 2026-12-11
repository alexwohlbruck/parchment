package app.parchment.lib.time

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val JS_ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

/** JavaScript's `Date.toISOString()`: always milliseconds, always `Z`. */
fun isoString(epochMs: Long): String = JS_ISO.format(Instant.ofEpochMilli(epochMs))

fun parseIsoMillis(text: String?): Long? = text?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
