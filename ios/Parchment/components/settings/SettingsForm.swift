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
struct SettingsSection<Content: View, Header: View, Footer: View>: View {
    let id: String
    @ViewBuilder let content: Content
    @ViewBuilder let header: Header
    var footer: Footer

    @Environment(\.flashingSection) private var flashing

    var body: some View {
        Section {
            content
                .listRowBackground(flashing == id ? Color(uiColor: .secondarySystemGroupedBackground).overlay(Theme.primary.opacity(0.18)) : nil)
        } header: {
            header.id(id)
        } footer: {
            footer
        }
    }
}

extension SettingsSection where Header == Text, Footer == EmptyView {
    init(_ title: LocalizedStringKey, id: String, @ViewBuilder content: () -> Content) {
        self.id = id
        self.content = content()
        header = Text(title)
        footer = EmptyView()
    }
}

extension SettingsSection where Header == Text {
    init(_ title: LocalizedStringKey, id: String, @ViewBuilder content: () -> Content, @ViewBuilder footer: () -> Footer) {
        self.id = id
        self.content = content()
        header = Text(title)
        self.footer = footer()
    }
}

extension SettingsSection where Header == SyncedHeader, Footer == EmptyView {
    init(_ title: LocalizedStringKey, id: String, syncKey: String, @ViewBuilder content: () -> Content) {
        self.id = id
        self.content = content()
        header = SyncedHeader(title: title, syncKey: syncKey)
        footer = EmptyView()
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

extension SettingsSection where Header == EmptyView, Footer == EmptyView {
    init(id: String, @ViewBuilder content: () -> Content) {
        self.id = id
        self.content = content()
        header = EmptyView()
        footer = EmptyView()
    }
}

extension EnvironmentValues {
    @Entry var flashingSection: String?
}
