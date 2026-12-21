package dev.watchlink.app

import android.content.Context
import org.json.JSONArray

data class FeatureInventoryItem(
    val id: String,
    val title: String,
    val status: String,
    val scope: String,
    val requirements: String,
    val limitation: String,
    val evidence: String,
)

object FeatureInventory {
    fun load(context: Context): List<FeatureInventoryItem> =
        context.assets.open("feature_matrix.json").bufferedReader(Charsets.UTF_8).use { parse(it.readText()) }

    fun parse(source: String): List<FeatureInventoryItem> {
        val json = JSONArray(source)
        return List(json.length()) { index ->
            val item = json.getJSONObject(index)
            FeatureInventoryItem(
                id = item.getString("id"),
                title = item.getString("title"),
                status = item.getString("status"),
                scope = item.getString("scope"),
                requirements = item.getString("requirements"),
                limitation = item.getString("limitation"),
                evidence = item.getString("evidence"),
            )
        }
    }
}

