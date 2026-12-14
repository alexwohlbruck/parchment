import SwiftUI

extension EnvironmentValues {
    /// The account button stands in iPhone Duo's vertical bar, so the dashboard's search row leaves it out.
    @Entry var accountInVerticalBar = false
}

extension View {
    /// Inside the dashboard's `NavigationStack`. On a vertical bar (iPhone Duo's cover and inner landscape) the account
    /// button is the dashboard's first bar item, under the status bar, at every sheet height. Horizontal bars are hidden
    /// here: the button stays beside search.
    func dashboardAccountBar() -> some View { modifier(DashboardAccountBar()) }
}

private struct DashboardAccountBar: ViewModifier {
    func body(content: Content) -> some View {
        #if compiler(>=6.4) && !targetEnvironment(macCatalyst)
        if #available(iOS 27.1, *) {
            VerticalAccountBar(content: content)
        } else {
            content.toolbar(.hidden, for: .navigationBar)
        }
        #else
        content.toolbar(.hidden, for: .navigationBar)
        #endif
    }
}

#if compiler(>=6.4) && !targetEnvironment(macCatalyst)
@available(iOS 27.1, *)
private struct VerticalAccountBar<Content: View>: View {
    let content: Content
    @Environment(\.toolbarVerticalEdge) private var edge

    var body: some View {
        content
            .environment(\.accountInVerticalBar, edge != nil)
            .toolbar {
                if edge != nil {
                    ToolbarItem(placement: .topBarTrailing) { AccountMenu(size: 36) }
                        .axisBehavior(.verticalPreferred)
                        .visibilityPriority(.high)
                }
            }
            .toolbar(edge != nil ? .automatic : .hidden, for: .navigationBar)
    }
}
#endif
