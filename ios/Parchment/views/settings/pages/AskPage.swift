import ParchmentKit
import SwiftUI

/// Settings → Ask, as `AskPage.vue`: whether Ask is on and suggested, what it may use, history, the key, and this
/// month's questions on the server's key.
struct AskPage: View {
    @Environment(Router.self) private var router
    var section: String?

    @State private var confirmingClear = false
    @Environment(\.locale) private var locale

    private let preferences = AskPreferencesStore.shared
    private let history = AskHistoryStore.shared
    private let ask = AskStore.shared

    private var values: AskPreferences { preferences.preferences }

    var body: some View {
        SettingsForm(section: section) {
            SettingsSection("settings.ask.title", id: "ask") {
                toggle(\.enabled, title: "settings.ask.enabled.title", description: "settings.ask.enabled.description", icon: "questionmark.bubble")
                if values.enabled {
                    toggle(\.suggest, title: "settings.ask.suggest.title", description: "settings.ask.suggest.description", icon: "return")
                }
            }
            if values.enabled {
                SettingsSection("settings.ask.data.title", id: "ask-data") {
                    toggle(\.shareLocation, title: "settings.ask.shareLocation.title", description: "settings.ask.shareLocation.description",
                           icon: "location.fill")
                    toggle(\.webSearch, title: "settings.ask.webSearch.title", description: "settings.ask.webSearch.description", icon: "globe")
                }
                SettingsSection("settings.ask.history.title", id: "ask-history") {
                    toggle(\.saveHistory, title: "settings.ask.history.save.title", description: "settings.ask.history.save.description",
                           icon: "clock.arrow.circlepath")
                    if values.saveHistory {
                        Picker(selection: Binding(get: { values.keepDays }, set: { days in update { $0.keepDays = days } })) {
                            ForEach(AskThreads.keepDaysOptions, id: \.self) { Text(verbatim: t("settings.ask.history.keep.options.\($0)")).tag($0) }
                        } label: {
                            SettingsItem(title: "settings.ask.history.keep.title", description: "settings.ask.history.keep.description", systemImage: "timer")
                        }
                    }
                    saved
                }
                SettingsSection("settings.ask.key.title", id: "ask-key") {
                    Button { router.push(.integrations(focus: "openrouter")) } label: {
                        LabeledContent {
                            Text("settings.ask.key.action")
                        } label: {
                            SettingsItem(title: "settings.ask.key.item", description: "settings.ask.key.description", systemImage: "key.fill")
                        }
                    }
                    .tint(.primary)
                }
                if let usage = AskText.usage(ask.access) {
                    SettingsSection("settings.ask.usage.title", id: "usage") { usageRow(usage) }
                }
            }
        }
        .pickerStyle(.menu)
        .navigationTitle("settings.ask.title")
        .confirmationDialog("settings.ask.history.clear.confirmTitle", isPresented: $confirmingClear, titleVisibility: .visible) {
            Button("settings.ask.history.clear.action", role: .destructive) { Task { await history.clear() } }
        } message: {
            Text("settings.ask.history.clear.confirmDescription")
        }
        .task {
            await history.load()
            await AskService.shared.loadAccess(fresh: true)
        }
    }

    private func toggle(_ key: WritableKeyPath<AskPreferences, Bool>, title: LocalizedStringKey, description: LocalizedStringKey,
                        icon: String) -> some View {
        Toggle(isOn: Binding(get: { values[keyPath: key] }, set: { on in update { $0[keyPath: key] = on } })) {
            SettingsItem(title: title, description: description, systemImage: icon)
        }
    }

    private func update(_ change: @escaping (inout AskPreferences) -> Void) {
        Task { await preferences.update(change) }
    }

    private var saved: some View {
        let count = history.threads.count
        return VStack(alignment: .leading, spacing: 10) {
            SettingsItem(title: Text("settings.ask.history.clear.title"),
                         description: Text(verbatim: t("settings.ask.history.clear.description", ["count": count])), systemImage: "trash")
            HStack(spacing: 8) {
                Button("settings.ask.history.see") { router.push(.ask(AskQuery())) }
                    .buttonStyle(.bordered)
                Button("settings.ask.history.clear.action", role: .destructive) { confirmingClear = true }
                    .buttonStyle(.bordered)
                    .disabled(count == 0)
            }
            .controlSize(.small)
            .padding(.leading, 40)
        }
    }

    private func usageRow(_ usage: AskText.Usage) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Text(usage.used, format: .number).font(.body.weight(.semibold))
                Text(verbatim: t("ask.usage.of", ["limit": usage.limit])).foregroundStyle(.secondary)
            }
            ProgressView(value: Double(usage.used), total: Double(max(usage.limit, 1)))
                .tint(usage.isNearLimit ? .red : Theme.primary)
                .accessibilityLabel(Text("ask.usage.questions"))
            Text(verbatim: t("ask.usage.resets", ["date": AskText.resetDay(usage.resetsAt)]))
                .font(.footnote)
                .foregroundStyle(.secondary)
        }
        .padding(.vertical, 4)
    }
}
