package app.parchment.lib.timeline

/**
 * What the Timeline can show. A link opened on a cold start arrives before the integrations do, so their
 * absence only means "no tracker" once they've settled.
 */
enum class TimelineGate {
    Locked, Waiting, NoIntegration, Open;

    companion object {
        fun of(hasAccess: Boolean, integrationsSettled: Boolean, locationHistoryActive: Boolean): TimelineGate = when {
            !hasAccess -> Locked
            locationHistoryActive -> Open
            integrationsSettled -> NoIntegration
            else -> Waiting
        }
    }
}
