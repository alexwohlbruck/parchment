package app.parchment.stores.moderation

import app.parchment.lib.moderation.ReportReason
import app.parchment.lib.moderation.ReportTarget
import app.parchment.services.moderation.ModerationService
import app.parchment.services.moderation.UserBlock
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** `blocks.store.ts`: the authors this account has blocked, so their content hides at once without a refetch. */
class BlocksStore(private val service: ModerationService) : AccountScoped {
    private var session: AccountSession? = null
    private val _blocks = MutableStateFlow<List<UserBlock>>(emptyList())
    val blocks: StateFlow<List<UserBlock>> = _blocks.asStateFlow()

    fun isBlocked(authorKey: String?, blocks: List<UserBlock> = _blocks.value): Boolean =
        authorKey != null && blocks.any { it.authorKey == authorKey }

    override suspend fun open(account: AccountSession) {
        session = account
    }

    override fun close() {
        session = null
        _blocks.value = emptyList()
    }

    suspend fun refresh() {
        val session = session ?: return
        try {
            val fresh = service.blocks(session.server)
            if (session === this.session) _blocks.value = fresh
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    suspend fun block(authorKey: String, label: String) {
        val session = session ?: error("No account is open")
        val created = service.block(session.server, authorKey, label)
        _blocks.value = listOf(created) + _blocks.value.filter { it.authorKey != authorKey }
    }

    suspend fun unblock(block: UserBlock) {
        val session = session ?: error("No account is open")
        service.unblock(session.server, block.id)
        _blocks.value = _blocks.value.filter { it.id != block.id }
    }

    suspend fun report(target: ReportTarget, reason: ReportReason, details: String) {
        val session = session ?: error("No account is open")
        service.report(session.server, target, reason, details)
    }
}
