import ParchmentKit
import SwiftUI

/// Configure or edit one integration, as `IntegrationForm.vue` in its dialog (or `OsmConnectedAccount.vue` for an
/// OAuth account): fields, test, capabilities, save and disconnect.
struct IntegrationEditor: View {
    let entry: IntegrationEntry
    let saved: () async -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var form: IntegrationForm?
    @State private var testing = false
    @State private var saving = false
    @State private var revealed: Set<String> = []
    @State private var confirmingDisconnect = false
    @State private var dependents: [IntegrationDependent] = []
    @State private var browser: BrowserPage?
    @State private var models: [LanguageModelOption] = []
    @State private var loadingModels = false

    private let service = SettingsBackends.integrations
    private var integration: IntegrationDefinition { entry.integration }
    private var record: ConfiguredIntegration? { entry.record }

    var body: some View {
        NavigationStack {
            Group {
                if let form { content(form) } else { ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity) }
            }
            .navigationTitle(Text(verbatim: t(record == nil ? "settings.integrations.configure" : "settings.integrations.edit",
                                              ["name": integration.name])))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                CancelItem { dismiss() }
                ConfirmItem("general.save", disabled: !(form?.canSave ?? false), busy: saving) { Task { await save() } }
            }
        }
        .interactiveDismissDisabled(saving || (form?.hasChanges ?? false))
        .task { await prepare() }
        .confirmationDialog("settings.integrations.disconnect.title", isPresented: $confirmingDisconnect, titleVisibility: .visible) {
            Button("settings.integrations.osm.disconnect", role: .destructive) { Task { await disconnect() } }
        } message: {
            Text(verbatim: disconnectMessage)
        }
        .fullScreenCover(item: $browser) { SafariView(url: $0.url).ignoresSafeArea() }
    }

    private func content(_ form: IntegrationForm) -> some View {
        GroupedForm {
            Section {
                HStack(spacing: 12) {
                    IntegrationTile(integration: integration, size: 44)
                    Text(verbatim: t("settings.integrations.descriptions.\(integration.id)"))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                Button("settings.integrations.viewDocs", systemImage: "arrow.up.right.square") {
                    if let url = URL(string: "https://docs.parchment.app/usage/integrations/\(integration.id)") { browser = BrowserPage(url: url) }
                }
            } footer: {
                if integration.scheme == "user-e2ee" { Text("settings.integrations.scheme.endToEnd.formNote") }
            }

            if integration.isOAuth {
                osmAccount
            } else {
                let fields = IntegrationSchemas.visibleFields(integration.configSchema, values: form.values)
                if !fields.isEmpty {
                    Section {
                        ForEach(fields, id: \.key) { fieldRow($0, form: form) }
                    }
                }
                Section {
                    LabeledContent {
                        if testing {
                            ProgressView()
                        } else {
                            Button("settings.integrations.test.button") { Task { await test() } }
                                .actionButton()
                                .disabled(!form.isFieldValid)
                        }
                    } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("settings.integrations.test.title")
                            Text("settings.integrations.test.description").font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                }
            }

            if !form.capabilities.isEmpty {
                Section("settings.integrations.capabilities.title") {
                    if !integration.isOAuth {
                        Toggle("general.enabled", isOn: Binding(get: { form.isEnabled }, set: { on in self.form?.setAll(on) }))
                            .disabled(form.capabilitiesLocked)
                    }
                    ForEach(form.capabilities, id: \.id) { capability in
                        Toggle(isOn: Binding(get: { capability.active == true }, set: { on in self.form?.set(capability: capability.id, on) })) {
                            Text(verbatim: t("settings.integrations.capabilities.\(capability.id)"))
                        }
                        .disabled(!integration.isOAuth && form.capabilitiesLocked)
                    }
                }
            }

            if record != nil {
                Section {
                    Button("settings.integrations.osm.disconnect", systemImage: "rectangle.portrait.and.arrow.right", role: .destructive) {
                        Task { await askToDisconnect() }
                    }
                }
            }
        }
        .disabled(saving)
    }

    @ViewBuilder
    private func fieldRow(_ field: IntegrationField, form: IntegrationForm) -> some View {
        let binding = Binding(get: { form.values[field.key] ?? field.defaultValue ?? "" }, set: { self.form?.set(field.key, $0) })
        let label = Text(verbatim: t(field.copyKey + ".label"))
        let prompt = Text(field.required ? "settings.integrations.validation.required" : "general.optional")
        let description = Localized.string(field.copyKey + ".description")
        let error = form.errors[field.key].flatMap { form.values[field.key] == nil && $0 == .required ? nil : $0 }
        VStack(alignment: .leading, spacing: 4) {
            switch field.kind {
            case .choice(let options):
                Picker(selection: binding) {
                    ForEach(options, id: \.self) { Text(verbatim: t(field.copyKey + ".values." + $0)).tag($0) }
                } label: { label }
            case .secret:
                LabeledContent {
                    HStack {
                        Group {
                            if revealed.contains(field.key) {
                                TextField(text: binding, prompt: prompt) { label }
                            } else {
                                SecureField(text: binding, prompt: prompt) { label }
                            }
                        }
                        .multilineTextAlignment(.trailing)
                        Button(revealed.contains(field.key) ? "general.hidePassword" : "general.showPassword",
                               systemImage: revealed.contains(field.key) ? "eye.slash" : "eye") {
                            if revealed.contains(field.key) { revealed.remove(field.key) } else { revealed.insert(field.key) }
                        }
                        .labelStyle(.iconOnly)
                        .buttonStyle(.borderless)
                        .foregroundStyle(.secondary)
                    }
                } label: { label }
            case .model:
                NavigationLink {
                    ModelPickerView(selection: binding, models: models, loading: loadingModels)
                        .task { await loadModels() }
                } label: {
                    LabeledContent {
                        let current = ModelPicker.current(binding.wrappedValue, models: models)
                        Text(verbatim: current?.name ?? ModelPicker.recommended[0].name)
                            .foregroundStyle(current == nil ? .tertiary : .secondary)
                    } label: { label }
                }
            case .text, .url:
                LabeledContent {
                    TextField(text: binding, prompt: prompt) { label }
                        .multilineTextAlignment(.trailing)
                        .keyboardType(field.kind == .url ? .URL : .default)
                } label: { label }
            }
            if let error {
                Text(LocalizedStringKey(error.copyKey)).font(.footnote).foregroundStyle(.red)
            } else if let description {
                Text(verbatim: description).font(.footnote).foregroundStyle(.secondary)
            }
        }
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()
    }

    @ViewBuilder
    private var osmAccount: some View {
        let name = record?.config?["osmDisplayName"]?.stringValue ?? ""
        Section {
            HStack(spacing: 12) {
                RemoteAvatar(url: record?.config?["osmProfileImageUrl"]?.stringValue.flatMap(URL.init(string:)),
                             initials: String(name.prefix(1)).uppercased(), size: 40)
                Text(verbatim: name).font(.headline)
            }
            Button("settings.integrations.osm.viewProfile", systemImage: "arrow.up.right.square") {
                let path = "user/\(name.pathEscaped)"
                if let url = URL(string: "https://www.openstreetmap.org/\(path)") { browser = BrowserPage(url: url) }
            }
        }
    }

    private func loadModels() async {
        guard models.isEmpty, !loadingModels else { return }
        loadingModels = true
        models = (try? await service.openRouterModels()) ?? []
        loadingModels = false
    }

    private var disconnectMessage: String {
        var message = t("settings.integrations.disconnect.description", ["name": integration.name])
        if !dependents.isEmpty {
            let names = Array(Set(dependents.map(\.name))).sorted().joined(separator: ", ")
            message += "\n\n" + t("settings.integrations.disconnect.dependentsWarning", ["count": dependents.count, "names": names])
        }
        return message
    }

    private func prepare() async {
        let active = Dictionary((record?.capabilities ?? []).map { ($0.id, $0.active ?? false) }, uniquingKeysWith: { $1 })
        var values = record == nil ? IntegrationSchemas.defaults(integration.configSchema, server: ServerStore.shared.selected) : [:]
        if let record {
            if integration.scheme == "user-e2ee" {
                if let credentials = IntegrationsStore.shared.dawarichCredentials() {
                    values = ["url": credentials.url, "apiToken": credentials.apiToken]
                }
            } else if let id = record.id, let full = try? await service.detail(id) {
                values = (full.config ?? [:]).compactMapValues(\.stringValue)
            } else {
                values = (record.config ?? [:]).compactMapValues(\.stringValue)
            }
        }
        form = IntegrationForm(schema: integration.configSchema, values: values, capabilities: integration.capabilities,
                               active: active, isConfigured: record != nil)
    }

    private func test() async {
        guard let form else { return }
        testing = true
        defer { testing = false }
        do {
            let result = try await service.test(integration.id, config: form.payload)
            self.form?.tested(result.success)
            if result.success {
                IntegrationsStore.shared.clearDegraded(integration.id)
                BannerStore.shared.show(String(localized: "settings.integrations.test.success"))
            } else {
                BannerStore.shared.error(result.message ?? String(localized: "settings.integrations.test.failure"))
            }
        } catch {
            self.form?.tested(false)
            BannerStore.shared.error((error as? ApiError)?.message ?? String(localized: "settings.integrations.test.error"))
        }
    }

    private func save() async {
        guard let form, form.canSave else { return }
        saving = true
        defer { saving = false }
        do {
            try await write(form)
            IntegrationsStore.shared.clearDegraded(integration.id)
            await LayersStore.shared.refreshConfiguredIntegrations()
            await saved()
            BannerStore.shared.show(t(record == nil ? "settings.integrations.created" : "settings.integrations.updated", ["name": integration.name]))
            dismiss()
        } catch {
            BannerStore.shared.error((error as? ApiError)?.message ?? String(localized: "settings.integrations.error"))
        }
    }

    /// A user-e2ee config goes into the personal blob; the server keeps only the record and its capabilities.
    private func write(_ form: IntegrationForm) async throws {
        let e2ee = integration.scheme == "user-e2ee"
        if let record, let id = record.id {
            if e2ee {
                if form.hasChanges { try await sealConfig(form.payload) }
                try await service.update(id, config: nil, capabilities: form.capabilities)
            } else {
                try await service.update(id, config: integration.isOAuth ? nil : form.payload, capabilities: form.capabilities)
            }
            return
        }
        let created = try await service.create(IntegrationCreate(
            integrationId: integration.id, config: e2ee ? [:] : form.payload, capabilities: form.capabilities,
            scheme: e2ee ? "user-e2ee" : nil, scope: e2ee ? nil : entry.scope))
        guard e2ee else { return }
        do {
            try await sealConfig(form.payload)
        } catch {
            if let id = created.id { try? await service.delete(id) }
            throw error
        }
    }

    private func sealConfig(_ config: [String: String]) async throws {
        let data = try JSONEncoder().encode(config)
        try await IdentityStore.shared.saveBlob("integration-config:\(integration.id)", plaintext: String(decoding: data, as: UTF8.self))
    }

    private func askToDisconnect() async {
        guard let id = record?.id else { return }
        dependents = (try? await service.dependents(id)) ?? []
        confirmingDisconnect = true
    }

    private func disconnect() async {
        guard let id = record?.id else { return }
        do {
            try await service.delete(id)
            await LayersStore.shared.refreshConfiguredIntegrations()
            await saved()
            BannerStore.shared.show(t("settings.integrations.disconnect.success", ["name": integration.name]))
            dismiss()
        } catch {
            BannerStore.shared.error((error as? ApiError)?.message ?? String(localized: "settings.integrations.error"))
        }
    }
}
