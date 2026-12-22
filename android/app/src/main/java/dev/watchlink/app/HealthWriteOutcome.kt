package dev.watchlink.app

sealed class HealthWriteOutcome(
    val wireStatus: String,
    open val detail: String,
) {
    val acknowledgesSource: Boolean
        get() = wireStatus == APPLIED || wireStatus == DELETED

    data class Applied(override val detail: String) : HealthWriteOutcome(APPLIED, detail)
    data class Deleted(override val detail: String) : HealthWriteOutcome(DELETED, detail)
    data class Deferred(override val detail: String) : HealthWriteOutcome(DEFERRED, detail)
    data class Skipped(override val detail: String) : HealthWriteOutcome(SKIPPED, detail)
    data class PermissionDenied(override val detail: String) : HealthWriteOutcome(PERMISSION_DENIED, detail)
    data class Malformed(override val detail: String) : HealthWriteOutcome(MALFORMED, detail)
    data class Failed(override val detail: String) : HealthWriteOutcome(FAILED, detail)

    companion object {
        const val APPLIED = "applied"
        const val DELETED = "deleted"
        const val DEFERRED = "deferred"
        const val SKIPPED = "skipped"
        const val PERMISSION_DENIED = "permission_denied"
        const val MALFORMED = "malformed"
        const val FAILED = "failed"
    }
}
