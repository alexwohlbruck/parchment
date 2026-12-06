import SwiftUI

/// A settings page's `Form`, opened at a section that then flashes, as the web's `navigateToSection`.
struct SettingsForm<Content: View>: View {
    /// The section to land on, the route's `#hash`.
    let section: String?
    @ViewBuilder let content: Content

    @State private var flashing: String?

    var body: some View {
        ScrollViewReader { proxy in
            Form { content }
                .environment(\.flashingSection, flashing)
                .task(id: section) {
                    guard let section else { return }
                    // After the push, so the large title has settled before the page scrolls under it.
                    try? await Task.sleep(for: .milliseconds(400))
                    withAnimation { proxy.scrollTo(section, anchor: .top) }
                    flashing = section
                    try? await Task.sleep(for: .milliseconds(1200))
                    withAnimation(.easeOut(duration: 0.5)) { flashing = nil }
                }
        }
    }
}

/// One of a page's sections, with the id search lands on.
struct SettingsSection<Content: View, Header: View>: View {
    let id: String
    @ViewBuilder let content: Content
    @ViewBuilder let header: Header

    @Environment(\.flashingSection) private var flashing

    var body: some View {
        Section {
            content
                .listRowBackground(flashing == id ? Color(uiColor: .secondarySystemGroupedBackground).overlay(Theme.primary.opacity(0.18)) : nil)
        } header: {
            header.id(id)
        }
    }
}

extension SettingsSection where Header == Text {
    init(_ title: LocalizedStringKey, id: String, @ViewBuilder content: () -> Content) {
        self.id = id
        self.content = content()
        header = Text(title)
    }
}

extension SettingsSection where Header == SyncedHeader {
    init(_ title: LocalizedStringKey, id: String, syncKey: String, @ViewBuilder content: () -> Content) {
        self.id = id
        self.content = content()
        header = SyncedHeader(title: title, syncKey: syncKey)
    }
}

/// A section title for a section that is itself one synced setting, such as Theme.
struct SyncedHeader: View {
    let title: LocalizedStringKey
    let syncKey: String

    var body: some View {
        HStack(spacing: 6) {
            Text(title)
            SyncScopeToggle(syncKey: syncKey)
        }
    }
}

extension SettingsSection where Header == EmptyView {
    init(id: String, @ViewBuilder content: () -> Content) {
        self.id = id
        self.content = content()
        header = EmptyView()
    }
}

extension EnvironmentValues {
    @Entry var flashingSection: String?
}
