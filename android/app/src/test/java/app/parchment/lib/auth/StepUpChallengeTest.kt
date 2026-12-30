package app.parchment.lib.auth

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepUpChallengeTest {
    @Test
    fun aPasskeyChallengeKeepsItsOptions() {
        val challenge = StepUpChallenge.of(Json.parseToJsonElement("""{"method":"passkey","options":{"challenge":"abc"}}""").jsonObject)
        assertTrue(challenge is StepUpChallenge.Passkey)
        assertEquals("""{"challenge":"abc"}""", (challenge as StepUpChallenge.Passkey).optionsJson)
    }

    @Test
    fun anythingElseIsAnEmailedCode() {
        assertEquals(StepUpChallenge.Email, StepUpChallenge.of(Json.parseToJsonElement("""{"method":"email"}""").jsonObject))
        assertEquals(StepUpChallenge.Email, StepUpChallenge.of(Json.parseToJsonElement("""{"method":"passkey"}""").jsonObject))
    }
}
