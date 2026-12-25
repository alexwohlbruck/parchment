package app.parchment.lib.onboarding

import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.types.IntegrationDefinition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ports `onboarding.test.ts`, `onboarding-dialog.test.ts` and `openstreetmap-step.test.ts`. */
class OnboardingStepsTest {
    @Test
    fun stepsFollowTheServersKeys() {
        assertEquals(listOf("welcome", "profile", "theme", "openstreetmap"), OnboardingStep.steps(needsKeys = false, passkeysOffered = true).map { it.id })
        assertEquals(
            listOf("welcome", "profile", "theme", "recovery-key", "passkey", "openstreetmap"),
            OnboardingStep.steps(needsKeys = true, passkeysOffered = true).map { it.id },
        )
        assertEquals(
            listOf("welcome", "profile", "theme", "recovery-key", "openstreetmap"),
            OnboardingStep.steps(needsKeys = true, passkeysOffered = false).map { it.id },
        )
    }

    @Test
    fun integrationsComeLastForASubscriber() {
        assertEquals(
            listOf("welcome", "profile", "theme", "openstreetmap", "integrations"),
            OnboardingStep.steps(needsKeys = false, passkeysOffered = true, integrationsOffered = true).map { it.id },
        )
        assertEquals(OnboardingAction.Finish, OnboardingStep.Integrations.action(isLast = true, osmConnected = false))
    }

    @Test
    fun onlyUnconfiguredFreeIntegrationsAreSetUp() {
        fun definition(id: String) = IntegrationDefinition(id, id, configSchema = "", capabilities = listOf("search"))
        val toConfigure = OnboardingIntegrations.toConfigure(
            listOf(definition("nominatim"), definition("wikidata"), definition("google")),
            listOf(ConfiguredIntegration(integrationId = "wikidata")),
        )
        assertEquals(listOf("nominatim"), toConfigure.map { it.id })
        assertEquals(mapOf("host" to "https://nominatim.openstreetmap.org"), OnboardingIntegrations.DEFAULT_CONFIGS["nominatim"])
    }

    @Test
    fun resumesBySavedIdElseAtTheStart() {
        val steps = OnboardingStep.steps(needsKeys = true, passkeysOffered = true)
        assertEquals(3, OnboardingStep.resumeIndex("recovery-key", steps))
        assertEquals(0, OnboardingStep.resumeIndex("nonexistent", steps))
        assertEquals(0, OnboardingStep.resumeIndex(null, steps))
        assertEquals(0, OnboardingStep.resumeIndex("passkey", OnboardingStep.steps(needsKeys = false, passkeysOffered = true)))
    }

    @Test
    fun theActionNamesWhatHappens() {
        assertEquals(OnboardingAction.Start, OnboardingStep.Welcome.action(isLast = false, osmConnected = false))
        assertEquals(OnboardingAction.Next, OnboardingStep.Theme.action(isLast = false, osmConnected = false))
        assertEquals(OnboardingAction.SkipPasskey, OnboardingStep.Passkey.action(isLast = false, osmConnected = false))
        assertEquals(OnboardingAction.SkipOpenStreetMap, OnboardingStep.OpenStreetMap.action(isLast = true, osmConnected = false))
        assertEquals(OnboardingAction.Finish, OnboardingStep.OpenStreetMap.action(isLast = true, osmConnected = true))
        assertTrue(OnboardingAction.SkipOpenStreetMap.isQuiet)
        assertFalse(OnboardingAction.Finish.isQuiet)
    }

    @Test
    fun usernameFollowsTheNames() {
        assertEquals("christophercolumbus", OnboardingProfile.autoAlias("Christopher", "Columbus"))
        assertEquals("alice", OnboardingProfile.autoAlias("Alice", ""))
        assertEquals("maryjanewatson", OnboardingProfile.autoAlias("Mary Jane", "Watson"))
        assertEquals("", OnboardingProfile.autoAlias("", ""))
    }

    @Test
    fun placeholderAvatarIsSeededByTheUsername() {
        assertEquals(OnboardingProfile.COLUMBUS_AVATAR, OnboardingProfile.placeholderAvatar(""))
        assertTrue(OnboardingProfile.placeholderAvatar("testuser").contains("seed=testuser"))
        assertTrue(OnboardingProfile.placeholderAvatar("user name").contains("seed=user%20name"))
    }

    @Test
    fun openStreetMapCallback() {
        assertEquals(OsmCallback.Connected, OsmCallback.parse("https://map.parchment.app/oauth/osm.html?status=connected"))
        assertEquals(OsmCallback.Failed("No access"), OsmCallback.parse("https://map.parchment.app/oauth/osm.html?status=error&message=No%20access"))
        assertEquals(OsmCallback.Failed(null), OsmCallback.parse("https://map.parchment.app/oauth/osm.html?status=error"))
    }
}
