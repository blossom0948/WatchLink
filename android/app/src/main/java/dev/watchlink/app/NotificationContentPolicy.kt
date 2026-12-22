package dev.watchlink.app

internal object NotificationContentPolicy {
    fun messagingSummary(messages: List<Pair<String?, String>>, maxMessages: Int = 3, maxChars: Int = 1_000): String {
        if (maxMessages <= 0 || maxChars <= 0) return ""
        val lines = messages.asSequence()
            .mapNotNull { (sender, text) ->
                val body = text.trim()
                if (body.isEmpty()) null else sender?.trim()?.takeIf { it.isNotEmpty() }
                    ?.let { "$it: $body" } ?: body
            }
            .toList()
            .takeLast(maxMessages)
        return lines.joinToString("\n").take(maxChars)
    }
}
