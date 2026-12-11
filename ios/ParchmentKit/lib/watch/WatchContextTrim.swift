import Foundation

/// Keeps a context inside WatchConnectivity's application-context limit (~64 KB) with room to spare.
public nonisolated enum WatchContextTrim {
    public static let budget = 48 * 1024
    public static let maxFriends = 12
    public static let maxFavourites = 24
    public static let maxRecents = 10

    /// Caps each list, then, while still over the budget, drops from the end of friends, favourites and recents in turn.
    public static func trimmed(_ context: WatchContext, budget: Int = budget) -> WatchContext {
        var context = context
        context.friends = Array(context.friends.prefix(maxFriends))
        context.favourites = Array(context.favourites.prefix(maxFavourites))
        context.recents = Array(context.recents.prefix(maxRecents))
        while WatchMessage.payloadSize(context) > budget {
            if !context.friends.isEmpty {
                context.friends.removeLast()
            } else if !context.favourites.isEmpty {
                context.favourites.removeLast()
            } else if !context.recents.isEmpty {
                context.recents.removeLast()
            } else {
                break
            }
        }
        return context
    }
}
