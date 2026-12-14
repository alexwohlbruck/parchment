import ParchmentKit
import SwiftUI

/// What a screen shows in place of a feature this plan doesn't include.
struct LockedFeatureView: View {
    let tier: LockedFeature.Tier
    var systemImage = "lock"

    var body: some View {
        ContentUnavailableView(LockedFeature.note(tier), systemImage: systemImage)
    }
}
