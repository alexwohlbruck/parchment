package app.parchment.lib.integrations

import app.parchment.lib.layers.IntegrationCapability

/**
 * The editor's rules, as `IntegrationForm.vue`: a changed config must pass a test before it saves, and the capability
 * switches stay locked until then. [testPassed] is the last test's verdict for the current values; null when untested.
 */
data class IntegrationForm(
    val schema: String,
    val isConfigured: Boolean,
    val initial: Map<String, String>,
    val values: Map<String, String> = initial,
    val capabilities: List<IntegrationCapability>,
    val testPassed: Boolean? = if (isConfigured) true else null,
) {
    val errors: Map<String, IntegrationFieldError> get() = IntegrationSchemas.errors(schema, values)
    val isFieldValid: Boolean get() = errors.isEmpty()
    val hasChanges: Boolean get() = IntegrationSchemas.payload(schema, values) != IntegrationSchemas.payload(schema, initial)
    private val unlocked: Boolean get() = (isConfigured && !hasChanges) || testPassed == true
    val canSave: Boolean get() = isFieldValid && unlocked
    val capabilitiesLocked: Boolean get() = !unlocked
    val isEnabled: Boolean get() = capabilities.any { it.active == true }
    val payload: Map<String, String> get() = IntegrationSchemas.payload(schema, values)

    fun set(key: String, value: String) = copy(values = values + (key to value), testPassed = null)

    /** A passing test turns everything on when nothing was. */
    fun tested(passed: Boolean): IntegrationForm = copy(testPassed = passed).let { if (passed && !it.isEnabled) it.setAll(true) else it }

    fun setAll(on: Boolean) = copy(capabilities = capabilities.map { IntegrationCapability(it.id, on) })

    fun setCapability(id: String, on: Boolean) = copy(capabilities = capabilities.map { if (it.id == id) IntegrationCapability(id, on) else it })

    companion object {
        fun create(schema: String, values: Map<String, String>, capabilities: List<String>, active: Map<String, Boolean>, isConfigured: Boolean) =
            IntegrationForm(
                schema = schema,
                isConfigured = isConfigured,
                initial = values,
                capabilities = capabilities.map { IntegrationCapability(it, if (isConfigured) active[it] ?: false else false) },
            )
    }
}
