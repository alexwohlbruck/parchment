package app.parchment.lib.recents

// The web's lib/recents/recent-subtitle.ts.

/** A recent's own subtitle with how long ago it happened appended; [fromNow] formats epoch ms, e.g. via `formatTimeAgo`. */
fun recentSubtitle(subtitle: String?, at: Long, fromNow: (Long) -> String): String =
    listOfNotNull(subtitle, if (at != 0L) fromNow(at) else null).filter { it.isNotEmpty() }.joinToString(" · ")
