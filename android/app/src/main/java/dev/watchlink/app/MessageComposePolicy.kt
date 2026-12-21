package dev.watchlink.app

internal object MessageComposePolicy {
    fun normalizeNumber(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.length !in 3..40 || trimmed.any { !it.isDigit() && it !in "+ ()-." }) return null
        val normalized = trimmed.filter { it.isDigit() || it == '+' }
        if (normalized.count(Char::isDigit) !in 7..24) return null
        if (normalized.drop(1).contains('+')) return null
        if (normalized.firstOrNull() == '+' && normalized.length < 9) return null
        if (normalized in setOf("112", "119")) return null
        return normalized
    }

    fun normalizeBody(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() && it.length <= 1000 }
}
