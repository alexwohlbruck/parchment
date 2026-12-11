package app.parchment.lib.feedback

/** An image to attach, checked as `FeedbackScreenshots.vue` checks them. */
class FeedbackScreenshot(val bytes: ByteArray, val mediaType: String) {
    val extension: String get() = TYPES[mediaType] ?: "jpg"

    enum class Problem { Type, TooLarge, Limit }

    companion object {
        const val LIMIT = 4
        const val MAX_BYTES = 10 * 1024 * 1024
        val TYPES = mapOf("image/png" to "png", "image/jpeg" to "jpg", "image/webp" to "webp")

        /** Adds what fits; the problems name what was left out. */
        fun add(candidates: List<FeedbackScreenshot>, current: List<FeedbackScreenshot>): Pair<List<FeedbackScreenshot>, List<Problem>> {
            val problems = mutableListOf<Problem>()
            val images = candidates.filter { it.mediaType in TYPES }
            if (images.size < candidates.size) problems += Problem.Type
            val fitting = images.filter { it.bytes.size <= MAX_BYTES }
            if (fitting.size < images.size) problems += Problem.TooLarge
            val room = (LIMIT - current.size).coerceAtLeast(0)
            if (fitting.size > room) problems += Problem.Limit
            return (current + fitting.take(room)) to problems
        }

        fun canSubmit(boardId: String?, title: String) = boardId != null && title.isNotBlank()
    }
}
