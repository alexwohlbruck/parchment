import Foundation

/// The friend list from `friends.service.ts`; the rest of Friends is 22.
struct FriendsService {
    var api: ApiClient = .shared

    func friends(server: URL) async throws -> [Friendship] {
        struct Response: Decodable { var friends: [Friendship] }
        let response: Response = try await api.get("friends", server: server)
        return response.friends
    }
}
