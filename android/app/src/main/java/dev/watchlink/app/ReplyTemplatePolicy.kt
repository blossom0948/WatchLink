package dev.watchlink.app

import org.json.JSONArray

internal object ReplyTemplatePolicy {
    val defaults = listOf("확인했어요", "곧 갈게요", "고마워요")

    fun normalize(values: Iterable<String>): List<String> = values
        .map { it.trim().take(24) }
        .filter(String::isNotBlank)
        .distinct()
        .take(3)
        .ifEmpty { defaults }

    fun decode(value: String?): List<String> = runCatching {
        val array = JSONArray(value ?: return defaults)
        normalize((0 until array.length()).mapNotNull { index -> array.optString(index).takeIf(String::isNotBlank) })
    }.getOrDefault(defaults)

    fun encode(values: Iterable<String>): String = JSONArray(normalize(values)).toString()
}
