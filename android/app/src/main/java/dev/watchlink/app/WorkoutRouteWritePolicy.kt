package dev.watchlink.app

import android.content.Context

/** Health Connect removes an existing route when a route-enabled session is updated without one. */
internal object WorkoutRouteWritePolicy {
    private const val PREFS = "watchlink_health"
    private const val ROUTED_WORKOUT_IDS = "routed_workout_ids"

    fun shouldSkipRouteLessUpdate(hasRouteWritePermission: Boolean, hasKnownRoute: Boolean): Boolean =
        hasRouteWritePermission && hasKnownRoute

    fun hasKnownRoute(context: Context, sourceId: String): Boolean = sourceId in ids(context)

    fun remember(context: Context, sourceId: String) {
        val values = ids(context).toMutableSet().apply { add(sourceId) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(ROUTED_WORKOUT_IDS, values).apply()
    }

    fun forget(context: Context, sourceId: String) {
        val values = ids(context).toMutableSet().apply { remove(sourceId) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(ROUTED_WORKOUT_IDS, values).apply()
    }

    private fun ids(context: Context): Set<String> = context
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getStringSet(ROUTED_WORKOUT_IDS, emptySet())?.toSet() ?: emptySet()
}
