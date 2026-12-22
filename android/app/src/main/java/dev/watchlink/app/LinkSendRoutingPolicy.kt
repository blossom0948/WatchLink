package dev.watchlink.app

internal object LinkSendRoutingPolicy {
    fun dispatch(
        serviceAvailable: Boolean,
        sendThroughService: () -> Boolean,
        enqueueDurably: () -> Boolean,
    ): Boolean = if (serviceAvailable) sendThroughService() else enqueueDurably()

    fun wasAccepted(stage: SendTicketStage): Boolean =
        stage != SendTicketStage.REJECTED && stage != SendTicketStage.EXPIRED
}
