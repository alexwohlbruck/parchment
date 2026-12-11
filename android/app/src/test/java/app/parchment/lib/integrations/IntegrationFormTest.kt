package app.parchment.lib.integrations

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrationFormTest {
    @Test
    fun `a new integration saves only after a passing test`() {
        var form = IntegrationForm.create("dawarichSchema", emptyMap(), listOf("locationHistory"), emptyMap(), isConfigured = false)
        assertFalse(form.canSave)
        form = form.set("url", "https://dawarich.example").set("apiToken", "secret")
        assertTrue(form.isFieldValid)
        assertFalse(form.canSave)
        assertTrue(form.capabilitiesLocked)
        form = form.tested(true)
        assertTrue(form.canSave)
        assertTrue(form.isEnabled)
        assertFalse(form.set("apiToken", "other").canSave)
    }

    @Test
    fun `a configured integration saves capabilities without a test`() {
        var form = IntegrationForm.create("apiKeySchema", mapOf("apiKey" to "k"), listOf("weather"), mapOf("weather" to true), isConfigured = true)
        assertTrue(form.canSave)
        assertFalse(form.capabilitiesLocked)
        assertTrue(form.setCapability("weather", false).canSave)
        form = form.set("apiKey", "new")
        assertFalse(form.canSave)
        assertTrue(form.capabilitiesLocked)
        form = form.set("apiKey", "k")
        assertFalse(form.hasChanges)
        assertTrue(form.canSave)
    }

    @Test
    fun `a failed test keeps save off`() {
        val form = IntegrationForm.create("apiKeySchema", mapOf("apiKey" to "k"), listOf("weather"), emptyMap(), isConfigured = false).tested(false)
        assertFalse(form.canSave)
        assertFalse(form.isEnabled)
    }
}
