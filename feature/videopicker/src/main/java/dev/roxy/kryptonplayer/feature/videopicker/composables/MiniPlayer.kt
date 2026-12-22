package dev.roxy.kryptonplayer.feature.videopicker.composables

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.common.playback.PlaybackStateSnapshot
import dev.roxy.kryptonplayer.core.ui.components.MochyMiniPlayerPill
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared chrome clearance flags reported by MediaPickerScreen so the app-level MiniPlayer
 * floats cleanly above both MochyNavigationDock and ExploreHighlightsSubNavBar without
 * overlapping or hovering awkwardly when a screen hides its bottom navigation bar.
 */
object MiniPlayerHostState {
    private data class ChromeState(
        val bottomNavHidden: Boolean,
        val exploreSubNavVisible: Boolean,
    )

    // Keyed per MediaPickerScreen instance so an outgoing screen's onDispose during
    // push/pop transitions never clobbers the active screen's dock/sub-nav visibility.
    private val chromeOwners = LinkedHashMap<Any, ChromeState>()

    private val _isExploreSubNavVisible = MutableStateFlow(false)
    val isExploreSubNavVisible: StateFlow<Boolean> = _isExploreSubNavVisible.asStateFlow()

    private val _isMediaPickerBottomNavHidden = MutableStateFlow(false)
    val isMediaPickerBottomNavHidden: StateFlow<Boolean> = _isMediaPickerBottomNavHidden.asStateFlow()

    fun updateMediaPickerChrome(
        owner: Any,
        bottomNavHidden: Boolean,
        exploreSubNavVisible: Boolean,
    ) {
        chromeOwners[owner] = ChromeState(
            bottomNavHidden = bottomNavHidden,
            exploreSubNavVisible = exploreSubNavVisible,
        )
        publishActiveChrome()
    }

    fun resetMediaPickerChrome(owner: Any) {
        if (chromeOwners.remove(owner) != null) {
            publishActiveChrome()
        }
    }

    private fun publishActiveChrome() {
        val active = chromeOwners.values.lastOrNull()
        _isMediaPickerBottomNavHidden.value = active?.bottomNavHidden ?: false
        _isExploreSubNavVisible.value = active?.exploreSubNavVisible ?: false
    }
}

/**
 * Determines whether the MiniPlayer should remain visible.
 * Keeps the capsule mounted during active, paused, loading, buffering, error, ended, and
 * non-cleared stopped states so transient transitions never make it flicker or vanish.
 * Hides only when playback has no current item (e.g. explicitly stopped with cleared playlist).
 */
fun shouldShowMiniPlayer(state: PlaybackStateSnapshot?): Boolean {
    if (state == null) return false
    val hasItem = state.currentItem != null
    if (!hasItem) return false
    return !state.isIdle ||
        state.isLoading ||
        state.isBuffering ||
        state.error != null ||
        state.isEnded ||
        state.playlist.isNotEmpty()
}

@Composable
fun rememberPlaybackState(playbackController: PlaybackController?): PlaybackStateSnapshot {
    val fallbackFlow = remember { MutableStateFlow(PlaybackStateSnapshot()) }
    val stateFlow = playbackController?.state ?: fallbackFlow
    val playbackState by stateFlow.collectAsStateWithLifecycle()
    return playbackState
}

/**
 * App-level mini player delegating directly to [MochyMiniPlayerPill] (exact Mochy Music v10.4.0
 * glass pill with 3D press tilt, swipe-left/right skip, swipe-up open, swipe-down dismiss, and no X button).
 */
@Composable
fun MiniPlayer(
    playbackController: PlaybackController,
    playbackState: PlaybackStateSnapshot = rememberPlaybackState(playbackController),
    onMiniPlayerClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: PlatformBackdrop? = null,
    onDismiss: (() -> Unit)? = null,
) {
    MochyMiniPlayerPill(
        playbackController = playbackController,
        playbackState = playbackState,
        onOpenPlayer = onMiniPlayerClick,
        modifier = modifier,
        horizontalInset = 24.dp,
        backdrop = backdrop,
        onDismiss = onDismiss,
    )
}
