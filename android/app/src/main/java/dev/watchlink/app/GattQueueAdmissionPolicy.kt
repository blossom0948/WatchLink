package dev.watchlink.app

internal object GattQueueAdmissionPolicy {
    fun canAccept(currentPackets: Int, incomingPackets: Int, capacity: Int = 1024): Boolean =
        currentPackets >= 0 && incomingPackets > 0 && capacity > 0 &&
            currentPackets.toLong() + incomingPackets.toLong() <= capacity.toLong()
}
