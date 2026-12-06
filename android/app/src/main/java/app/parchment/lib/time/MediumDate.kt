package app.parchment.lib.time

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** An ISO instant as the locale's medium date ("Nov 17, 2026"); null when it doesn't parse. */
fun mediumDate(iso: String, zone: ZoneId = ZoneId.systemDefault()): String? = runCatching {
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(Instant.parse(iso).atZone(zone))
}.getOrNull()
