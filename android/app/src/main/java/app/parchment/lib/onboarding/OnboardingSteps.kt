package app.parchment.lib.onboarding

import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.types.IntegrationDefinition
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/** The onboarding steps and their rules, as `OnboardingDialog.vue` and `ProfileSetupStep.vue` decide them. */
enum class OnboardingStep(val id: String) {
    Welcome("welcome"), Profile("profile"), Theme("theme"), RecoveryKey("recovery-key"), Passkey("passkey"), OpenStreetMap("openstreetmap"),
    Integrations("integrations");

    fun action(isLast: Boolean, osmConnected: Boolean): OnboardingAction = when {
        this == Passkey -> OnboardingAction.SkipPasskey
        this == OpenStreetMap && !osmConnected -> OnboardingAction.SkipOpenStreetMap
        this == Welcome && !isLast -> OnboardingAction.Start
        isLast -> OnboardingAction.Finish
        else -> OnboardingAction.Next
    }

    companion object {
        /**
         * Recovery words only while the server has no keys; the passkey offer goes with them, where passkeys work.
         * Integrations last, for a subscriber on a server that bills.
         */
        fun steps(needsKeys: Boolean, passkeysOffered: Boolean, integrationsOffered: Boolean = false): List<OnboardingStep> = buildList {
            addAll(listOf(Welcome, Profile, Theme))
            if (needsKeys) {
                add(RecoveryKey)
                if (passkeysOffered) add(Passkey)
            }
            add(OpenStreetMap)
            if (integrationsOffered) add(Integrations)
        }

        /** The saved step's place, or the start when it's gone from the list. */
        fun resumeIndex(saved: String?, steps: List<OnboardingStep>): Int =
            steps.indexOfFirst { it.id == saved }.coerceAtLeast(0)

        fun fromId(id: String?): OnboardingStep? = entries.firstOrNull { it.id == id }
    }
}

enum class OnboardingAction(val key: String) {
    Start("onboarding.welcome.start"),
    Next("general.continue"),
    Finish("onboarding.finish"),
    SkipPasskey("settings.identity.recoveryKey.passkeyOffer.skipForNow"),
    SkipOpenStreetMap("onboarding.openstreetmap.skip");

    /** Skips are quiet; everything else is the prominent action. */
    val isQuiet: Boolean get() = this == SkipPasskey || this == SkipOpenStreetMap
}

/** `IntegrationsSetupStep.vue`: the free integrations, set up on the user's behalf and listed first. */
object OnboardingIntegrations {
    val DEFAULT_CONFIGS: Map<String, Map<String, String>> = mapOf(
        "nominatim" to mapOf("host" to "https://nominatim.openstreetmap.org"),
        "overpass" to mapOf("host" to "https://overpass-api.de/api/interpreter"),
        "wikidata" to emptyMap(), "wikipedia" to emptyMap(), "wikimedia" to emptyMap(),
    )

    fun isFree(id: String) = id in DEFAULT_CONFIGS

    /** The free integrations the user hasn't configured; each is set up with every capability on. */
    fun toConfigure(available: List<IntegrationDefinition>, configured: List<ConfiguredIntegration>): List<IntegrationDefinition> {
        val have = configured.map { it.integrationId }.toSet()
        return available.filter { isFree(it.id) && it.id !in have }
    }
}

object OnboardingProfile {
    /** The username that follows the names until the user types their own. */
    fun autoAlias(firstName: String, lastName: String): String =
        (firstName + lastName).filterNot { it.isWhitespace() }.lowercase()

    const val COLUMBUS_AVATAR =
        "https://api.dicebear.com/9.x/open-peeps/svg?seed=f&accessories=eyepatch&skinColor=d08b5b&accessoriesProbability=100&face=driven&facialHair=moustache1&facialHairProbability=100&head=hatHip&backgroundColor=b6e3f4"

    /** Saved as the picture when the user picks none. */
    fun placeholderAvatar(alias: String): String {
        if (alias.isEmpty()) return COLUMBUS_AVATAR
        return "https://api.dicebear.com/9.x/open-peeps/svg?seed=${encodeUriComponent(alias)}&backgroundColor=b6e3f4,c0aede,d1d4f9,ffd5dc,ffdfbf"
    }

    /** `encodeURIComponent`: Java's form encoding, with spaces and its extra escapes undone. */
    private fun encodeUriComponent(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
        .replace("+", "%20").replace("%21", "!").replace("%27", "'").replace("%28", "(").replace("%29", ")").replace("%7E", "~")
}

/** What `/oauth/osm.html` came back with. */
sealed interface OsmCallback {
    data object Connected : OsmCallback
    /** The server's message, or null for `settings.integrations.osm.authError`. */
    data class Failed(val message: String?) : OsmCallback

    companion object {
        const val PATH = "/oauth/osm.html"

        fun parse(url: String): OsmCallback {
            val query = runCatching { URI(url).rawQuery }.getOrNull().orEmpty()
            val params = query.split('&').filter { it.isNotEmpty() }.associate {
                val (k, v) = it.split('=', limit = 2).let { parts -> parts[0] to parts.getOrElse(1) { "" } }
                URLDecoder.decode(k, Charsets.UTF_8.name()) to URLDecoder.decode(v, Charsets.UTF_8.name())
            }
            return if (params["status"] == "connected") Connected else Failed(params["message"]?.takeIf { it.isNotEmpty() })
        }
    }
}
