import ParchmentKit

/// The editor's rules, as `IntegrationForm.vue`: a changed config must pass a test before it saves, and the capability
/// switches stay locked until then.
nonisolated struct IntegrationForm: Equatable {
    let schema: String
    let isConfigured: Bool
    let initial: [String: String]
    var values: [String: String]
    var capabilities: [ConfiguredIntegration.Capability]
    /// The last test's verdict for the current values; nil when untested.
    private(set) var testPassed: Bool?

    init(schema: String, values: [String: String], capabilities: [String], active: [String: Bool], isConfigured: Bool) {
        self.schema = schema
        self.isConfigured = isConfigured
        initial = values
        self.values = values
        self.capabilities = capabilities.map { .init(id: $0, active: isConfigured ? active[$0] ?? false : false) }
        testPassed = isConfigured ? true : nil
    }

    var errors: [String: IntegrationFieldError] { IntegrationSchemas.errors(schema, values: values) }
    var isFieldValid: Bool { errors.isEmpty }
    var hasChanges: Bool { IntegrationSchemas.payload(schema, values: values) != IntegrationSchemas.payload(schema, values: initial) }

    var canSave: Bool {
        guard isFieldValid else { return false }
        return (isConfigured && !hasChanges) || testPassed == true
    }

    var capabilitiesLocked: Bool { !((isConfigured && !hasChanges) || testPassed == true) }
    var isEnabled: Bool { capabilities.contains { $0.active == true } }

    mutating func set(_ key: String, _ value: String) {
        values[key] = value
        testPassed = nil
    }

    /// A passing test turns everything on when nothing was.
    mutating func tested(_ passed: Bool) {
        testPassed = passed
        if passed, !isEnabled { setAll(true) }
    }

    mutating func setAll(_ on: Bool) {
        capabilities = capabilities.map { .init(id: $0.id, active: on) }
    }

    mutating func set(capability id: String, _ on: Bool) {
        capabilities = capabilities.map { $0.id == id ? .init(id: id, active: on) : $0 }
    }

    var payload: [String: String] { IntegrationSchemas.payload(schema, values: values) }
}
