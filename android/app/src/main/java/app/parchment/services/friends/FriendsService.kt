package app.parchment.services.friends

import app.parchment.lib.api.ApiClient
import app.parchment.types.Friendship
import app.parchment.types.Friendships

/** The friend list half of the web's friends.service.ts; invitations and requests come with Friends. */
class FriendsService(private val api: ApiClient) {
    suspend fun friends(server: String): List<Friendship> = api.get<Friendships>("friends", server).friends
}
