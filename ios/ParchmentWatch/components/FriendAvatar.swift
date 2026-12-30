import ParchmentKit
import SwiftUI

/// A friend's picture from the phone (E4), or the system's person glyph until it arrives.
struct FriendAvatar: View {
    let friend: WatchContext.Friend
    @ScaledMetric private var size: CGFloat

    @State private var images = ImageStore.shared

    init(friend: WatchContext.Friend, relativeTo style: Font.TextStyle = .body, base: CGFloat = 26) {
        self.friend = friend
        _size = ScaledMetric(wrappedValue: base, relativeTo: style)
    }

    var body: some View {
        if let key = friend.avatar, let image = images.image(key) {
            Image(uiImage: image)
                .resizable()
                .scaledToFill()
                .frame(width: size, height: size)
                .clipShape(.circle)
                .accessibilityHidden(true)
        } else {
            Image(systemName: "person.crop.circle.fill")
                .resizable()
                .frame(width: size, height: size)
                .foregroundStyle(.secondary)
                .accessibilityHidden(true)
        }
    }
}
