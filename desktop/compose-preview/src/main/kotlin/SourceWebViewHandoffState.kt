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
    enum class Phase { Opening, Loading, ReadyToConfirm, Committing, Complete, Failed, Cancelled }

    private val host = URI(SourceWebViewProtocol.sourceUrl(sourceUrl)).host.lowercase()
    private var currentNavigation = -1L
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
        phase = Phase.Committing
        return currentNavigation
    }

    fun acknowledged(source: String, session: String, navigation: Long, imported: Boolean) {
        if (matches(source, session) && navigation == currentNavigation && phase == Phase.Committing)
            phase = if (imported) Phase.Complete else Phase.Failed
    }

    /** True means request backend cancellation and close this session now. */
    fun cancel(): Boolean {
        if (phase == Phase.Cancelled || phase == Phase.Complete) return false
        phase = Phase.Cancelled
        return true
    }
}
