package app.parchment.services.sync

import app.parchment.stores.library.BookmarksStore
import app.parchment.stores.library.CanvasesStore
import app.parchment.stores.library.RoutesStore
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject

/**
 * The library's queued writes (`mutation-handlers.ts`), registered at launch so an entry from an earlier launch always
 * finds its handler. Canvas creates register once the app can make them offline.
 */
fun registerLibraryMutations(registry: MutationRegistry, bookmarks: BookmarksStore, canvases: CanvasesStore, routes: RoutesStore) {
    fun handler(execute: suspend (JsonElement, MutationContext) -> Unit, rollback: (JsonElement) -> Unit) = object : MutationHandler {
        override suspend fun execute(payload: JsonElement, ctx: MutationContext) = execute(payload, ctx)
        override fun rollback(payload: JsonElement) = rollback(payload)
    }
    fun JsonElement.field(name: String) = jsonObject[name]
    registry.register(BookmarksStore.CREATE, handler(bookmarks::replayCreate, bookmarks::rollbackCreate))
    registry.register(BookmarksStore.UPDATE, handler(bookmarks::replayUpdate) { bookmarks.rollbackRestore(it.field("previous")) })
    registry.register(BookmarksStore.REMOVE, handler(bookmarks::replayRemove) { bookmarks.rollbackRestore(it.field("bookmark")) })
    registry.register(CanvasesStore.CREATE, handler(canvases::replayCreate, canvases::rollbackCreate))
    registry.register(CanvasesStore.UPDATE, handler(canvases::replayUpdate) { canvases.rollbackRestore(it.field("previous")) })
    registry.register(CanvasesStore.DELETE, handler(canvases::replayDelete) { canvases.rollbackRestore(it.field("previous")) })
    registry.register(RoutesStore.CREATE, handler(routes::replayCreate, routes::rollbackCreate))
    registry.register(RoutesStore.UPDATE, handler(routes::replayUpdate) { routes.rollbackRestore(it.field("previous")) })
    registry.register(RoutesStore.DELETE, handler(routes::replayDelete) { routes.rollbackRestore(it.field("previous")) })
}
