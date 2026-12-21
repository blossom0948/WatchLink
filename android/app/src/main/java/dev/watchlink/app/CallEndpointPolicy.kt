package dev.watchlink.app

internal object CallEndpointPolicy {
    fun isAvailable(requestedId: String, availableIds: Set<String>): Boolean =
        requestedId.isNotBlank() && requestedId in availableIds

    fun canRequest(activeCallCount: Int, requestedId: String, availableIds: Set<String>): Boolean =
        activeCallCount > 0 && isAvailable(requestedId, availableIds)
}
