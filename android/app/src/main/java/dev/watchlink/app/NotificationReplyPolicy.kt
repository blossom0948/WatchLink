package dev.watchlink.app

import android.app.RemoteInput

internal object NotificationReplyPolicy {
    fun supportsTextReply(allowFreeFormInput: Boolean, dataOnly: Boolean): Boolean =
        allowFreeFormInput && !dataOnly

    fun supportsTextReply(remoteInputs: Array<RemoteInput>?): Boolean =
        remoteInputs.orEmpty().any { input -> supportsTextReply(input.allowFreeFormInput, input.isDataOnly) }
}
