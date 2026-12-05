import SwiftUI

struct OAuthConsentView: View {
    let query: [String: String]
    let route: AppRoute

    var body: some View {
        PagePlaceholder(title: String(localized: "oauthConsent.title \(query["client_id"] ?? AppInfo.nameShort)"), route: route)
    }
}
