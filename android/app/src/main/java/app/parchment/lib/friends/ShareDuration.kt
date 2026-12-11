package app.parchment.lib.friends

import app.parchment.lib.i18n.Translate
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.roundToLong

// The web's lib/friends/share-duration.ts and the server's isShareActive.

enum class ShareDuration(val id: String) {
    OneHour("1h"),
    FourHours("4h"),
    Tomorrow("tomorrow"),
    Indefinite("indefinite");

    val labelKey get() = "friends.sharing.duration.$id"

    /** The sharer's local time; "tomorrow" before 04:00 means 09:00 today. Null never ends. */
    fun expiry(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Instant? = when (this) {
        OneHour -> now.plusSeconds(3_600)
        FourHours -> now.plusSeconds(4 * 3_600)
        Indefinite -> null
        Tomorrow -> {
            val local = now.atZone(zone)
            val day = if (local.hour >= NIGHT_ENDS_HOUR) local.toLocalDate().plusDays(1) else local.toLocalDate()
            day.atTime(LocalTime.of(TOMORROW_ENDS_HOUR, 0)).atZone(zone).toInstant()
        }
    }

    companion object {
        private const val NIGHT_ENDS_HOUR = 4
        private const val TOMORROW_ENDS_HOUR = 9

        sealed interface TimeLeft {
            data class Minutes(val n: Long) : TimeLeft
            data class Hours(val n: Long) : TimeLeft
        }

        /** Minutes rounded up below an hour, else hours rounded. */
        fun timeLeft(expiresAt: Instant, now: Instant = Instant.now()): TimeLeft? {
            val ms = Duration.between(now, expiresAt).toMillis()
            if (ms <= 0) return null
            val minutes = ceil(ms / 60_000.0).toLong()
            return if (minutes < 60) TimeLeft.Minutes(minutes) else TimeLeft.Hours((minutes / 60.0).roundToLong())
        }

        fun formatTimeLeft(expiresAt: Instant?, t: Translate, now: Instant = Instant.now()): String? =
            when (val left = expiresAt?.let { timeLeft(it, now) }) {
                is TimeLeft.Minutes -> t("friends.sharing.minutesLeft", mapOf("n" to left.n.toString()))
                is TimeLeft.Hours -> t("friends.sharing.hoursLeft", mapOf("n" to left.n.toString()))
                null -> null
            }

        /** `formatShareStatus`: until when, in the user's clock format, then the time left. */
        fun formatStatus(expiresAt: Instant?, t: Translate, formatTime: (Instant) -> String, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
            expiresAt ?: return t("friends.sharing.untilTurnedOff", emptyMap())
            val time = formatTime(expiresAt)
            val tomorrow = expiresAt.atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate().plusDays(1)
            val until = t(if (tomorrow) "friends.sharing.untilTomorrow" else "friends.sharing.until", mapOf("time" to time))
            return formatTimeLeft(expiresAt, t, now)?.let { "$until · $it" } ?: until
        }

        fun isActive(enabled: Boolean, expiresAt: Instant?, now: Instant = Instant.now()) = enabled && (expiresAt == null || expiresAt.isAfter(now))
    }
}
