package dev.nooir.desktop.compose

import java.net.URI

/**
 * UI-thread state for one source-browser opening. The transport adapter may
 * report Ready only from the owned backend after confinement and private
 * browser setup; JavaScript, page addresses and frame messages cannot do so.
 * The backend still owns and validates the ticket and serializes cancel/commit.
 */
internal class SourceWebViewHandoffState(
    private val sourceId: String,
    private val sessionId: String,
    sourceUrl: String,
) {
    enum class Phase { Opening, Loading, ReadyToConfirm, Committing, Cancelling, Complete, Failed, Cancelled, OutcomeUnknown }

    private val host = URI(SourceWebViewProtocol.sourceUrl(sourceUrl)).host.lowercase()
    private var currentNavigation = -1L
    private var confirmedNavigation: Long? = null
    private var cancellationRejected = false
    private var commitRejected = false
    var phase = Phase.Opening
        private set

    private fun matches(source: String, session: String) = source == sourceId && session == sessionId

    fun loading(source: String, session: String, navigation: Long) {
        if (matches(source, session) && navigation > currentNavigation &&
            phase in setOf(Phase.Opening, Phase.Loading, Phase.ReadyToConfirm)) {
            currentNavigation = navigation
            phase = Phase.Loading
        }
    }

    fun confinedPageReady(source: String, session: String, navigation: Long, pageUrl: String) {
        if (!matches(source, session) || navigation != currentNavigation || phase != Phase.Loading) return
        val approved = runCatching {
            URI(SourceWebViewProtocol.sourceUrl(pageUrl)).host.equals(host, ignoreCase = true)
        }.getOrDefault(false)
        phase = if (approved) Phase.ReadyToConfirm else Phase.Failed
    }

    /** Call only from the explicit UI confirmation click. A second click is a no-op. */
    fun confirm(): Long? {
        if (phase != Phase.ReadyToConfirm) return null
        confirmedNavigation = currentNavigation
        phase = Phase.Committing
        return currentNavigation
    }

    fun acknowledged(source: String, session: String, navigation: Long, imported: Boolean) {
        if (!matches(source, session) || navigation != confirmedNavigation ||
            phase !in setOf(Phase.Committing, Phase.Cancelling)) return
        // A commit that wins the backend's serialized cancel/commit race is
        // still a successful import, even if the local user requested cancel.
        if (imported) phase = Phase.Complete
        else if (phase == Phase.Committing || cancellationRejected) phase = Phase.Failed
        else commitRejected = true // Wait for the cancel acknowledgement (which may arrive later).
    }

    /** True means request backend cancellation. Do not report it as complete until acknowledged. */
    fun cancel(): Boolean {
        if (phase in setOf(Phase.Cancelling, Phase.Cancelled, Phase.Complete, Phase.OutcomeUnknown)) return false
        phase = Phase.Cancelling
        return true
    }

    /** The backend returns true only if it removed this owner's still-pending ticket. */
    fun cancellationAcknowledged(source: String, session: String, navigation: Long, cancelled: Boolean) {
        if (!matches(source, session) || navigation != currentNavigation || phase != Phase.Cancelling) return
        if (cancelled) phase = Phase.Cancelled
        else {
            cancellationRejected = true
            if (confirmedNavigation == null || commitRejected) phase = Phase.Failed
        }
        // If a confirmation was sent and removal lost the race, await the
        // commit acknowledgement rather than claiming that nothing was imported.
    }

    /** The IPC failed before the outcome was known; never claim cancellation or success. */
    fun transportFailed() {
        if (phase in setOf(Phase.Cancelled, Phase.Complete, Phase.Failed, Phase.OutcomeUnknown)) return
        phase = if (confirmedNavigation != null) Phase.OutcomeUnknown else Phase.Failed
    }
}
