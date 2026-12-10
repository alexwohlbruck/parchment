import ParchmentKit
import SwiftUI

struct OAuthConsentView: View {
    let query: [String: String]
    let route: AppRoute

    var body: some View {
        PagePlaceholder(title: t("oauthConsent.title", ["name": query["client_id"] ?? AppInfo.nameShort]), route: route)
    }
}
