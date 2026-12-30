package app.parchment.lib.connectivity

/**
 * The default network from the platform's callbacks: usable while it has validated internet and the app isn't blocked
 * from it, as a background process often is until a car or widget binds it.
 */
class DefaultNetwork<N : Any> {
    /** [fresh]: usable again or a different network, so connections opened before it are suspect. */
    data class Change(val usable: Boolean, val fresh: Boolean)

    private var current: N? = null
    private var validated = false
    private var blocked = false

    val usable: Boolean get() = current != null && validated && !blocked

    fun capabilities(network: N, validated: Boolean): Change = update(network) { this.validated = validated }

    fun blocked(network: N, blocked: Boolean): Change = update(network) { this.blocked = blocked }

    /** A loss counts only for the current default; a switch can report the old network lost after the new one arrives. */
    fun lost(network: N): Change? {
        if (network != current) return null
        current = null
        return Change(usable = false, fresh = false)
    }

    private inline fun update(network: N, apply: () -> Unit): Change {
        val wasUsable = usable
        val switched = network != current
        if (switched) {
            current = network
            validated = false
            blocked = false
        }
        apply()
        return Change(usable, fresh = usable && (switched || !wasUsable))
    }
}
