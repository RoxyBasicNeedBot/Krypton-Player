package dev.roxy.kryptonplayer.feature.player.ui.soundtrack

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.data.repository.SoundtrackItem
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.PlayerViewModel
import dev.roxy.kryptonplayer.feature.player.ShazamRecognitionUiState
import dev.roxy.kryptonplayer.feature.player.SoundtrackUiState
import dev.roxy.kryptonplayer.feature.player.ui.FamPlayerMonochrome
import kotlinx.coroutines.delay

data class ShazamPreviewInfo(
    val title: String,
    val artist: String,
    val coverUrl: String?
)

private const val DEFAULT_PREVIEW_DURATION_MS = 30000L

private fun formatMillis(ms: Long): String {
    val totalSecs = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSecs / 60L
    val secs = totalSecs % 60L
    return String.format("%02d:%02d", mins, secs)
}

private fun releaseMediaPlayerSafely(player: MediaPlayer?) {
    if (player == null) return
    try {
        if (player.isPlaying) {
            player.stop()
        }
    } catch (_: Exception) {
        // Ignore IllegalStateException if player is still preparing or already stopped
    }
    try {
        player.reset()
    } catch (_: Exception) {
        // Ignore reset failures on released/error players
    }
    try {
        player.release()
    } catch (_: Exception) {
        // Ignore release failures
    }
}

private fun openUrlSafely(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
    }
}

private fun shareTrackSafely(context: Context, title: String, artist: String, shareUrl: String) {
    try {
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(
                Intent.EXTRA_TEXT,
                "Check out \"$title\" by $artist: $shareUrl"
            )
            type = "text/plain"
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share Track"))
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to share track", Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundtrackFinderBottomSheet(
    viewModel: PlayerViewModel,
    videoTitle: String,
    videoUri: Uri? = null,
    currentPositionMs: Long = 0L,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Shazam Audio, 1 = Movie Soundtracks

    val shazamState by viewModel.shazamState.collectAsStateWithLifecycle()
    val soundtrackState by viewModel.soundtrackState.collectAsStateWithLifecycle()

    var isBoostEnabled by remember { mutableStateOf(true) }
    val latestBoostEnabled by rememberUpdatedState(isBoostEnabled)

    var playingPreviewUrl by remember { mutableStateOf<String?>(null) }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var previewCurrentPositionMs by remember { mutableLongStateOf(0L) }
    var previewDurationMs by remember { mutableLongStateOf(DEFAULT_PREVIEW_DURATION_MS) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var isPreviewPreparing by remember { mutableStateOf(false) }
    var previewTrackInfo by remember { mutableStateOf<ShazamPreviewInfo?>(null) }

    val initialCleanQuery = remember(videoTitle) {
        dev.roxy.kryptonplayer.core.common.Utils.cleanMediaTitle(videoTitle).first
    }
    var searchQuery by remember(initialCleanQuery) { mutableStateOf(initialCleanQuery) }

    fun clearPreviewState(releasePlayer: Boolean = true) {
        val existing = previewPlayer
        previewPlayer = null
        playingPreviewUrl = null
        isPreviewPlaying = false
        isPreviewPreparing = false
        previewCurrentPositionMs = 0L
        previewDurationMs = DEFAULT_PREVIEW_DURATION_MS
        previewTrackInfo = null
        if (releasePlayer) {
            releaseMediaPlayerSafely(existing)
        }
    }

    fun stopAudioPreview() {
        clearPreviewState(releasePlayer = true)
    }

    fun playAudioPreview(url: String, title: String? = null, artist: String? = null, coverUrl: String? = null) {
        if (url.isBlank()) return
        try {
            val currentPlayer = previewPlayer
            if (playingPreviewUrl == url && currentPlayer != null) {
                if (isPreviewPreparing) return
                if (isPreviewPlaying) {
                    currentPlayer.pause()
                    isPreviewPlaying = false
                } else {
                    currentPlayer.start()
                    isPreviewPlaying = true
                }
                return
            }

            clearPreviewState(releasePlayer = true)
            playingPreviewUrl = url
            isPreviewPreparing = true
            isPreviewPlaying = false
            previewCurrentPositionMs = 0L
            previewDurationMs = DEFAULT_PREVIEW_DURATION_MS
            previewTrackInfo = ShazamPreviewInfo(
                title = title ?: "Audio Preview",
                artist = artist ?: "30s Preview",
                coverUrl = coverUrl
            )

            val createdPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(url)
                setOnPreparedListener { mp ->
                    if (previewPlayer !== mp) {
                        releaseMediaPlayerSafely(mp)
                        return@setOnPreparedListener
                    }
                    try {
                        val dur = mp.duration.toLong()
                        if (dur > 0L) previewDurationMs = dur
                        mp.start()
                        isPreviewPreparing = false
                        isPreviewPlaying = true
                    } catch (_: Exception) {
                        clearPreviewState(releasePlayer = true)
                        Toast.makeText(context, "Unable to play preview", Toast.LENGTH_SHORT).show()
                    }
                }
                setOnCompletionListener { mp ->
                    if (previewPlayer !== mp) return@setOnCompletionListener
                    clearPreviewState(releasePlayer = true)
                }
                setOnErrorListener { mp, _, _ ->
                    if (previewPlayer !== mp) return@setOnErrorListener true
                    clearPreviewState(releasePlayer = true)
                    Toast.makeText(context, "Unable to load preview", Toast.LENGTH_SHORT).show()
                    true
                }
            }
            previewPlayer = createdPlayer
            createdPlayer.prepareAsync()
        } catch (_: Exception) {
            clearPreviewState(releasePlayer = true)
            Toast.makeText(context, "Unable to play preview", Toast.LENGTH_SHORT).show()
        }
    }

    fun pauseResumeAudioPreview() {
        val mp = previewPlayer ?: return
        if (isPreviewPreparing) return
        try {
            if (mp.isPlaying) {
                mp.pause()
                isPreviewPlaying = false
            } else {
                mp.start()
                isPreviewPlaying = true
            }
        } catch (_: Exception) {
            clearPreviewState(releasePlayer = true)
        }
    }

    fun seekAudioPreview(targetPosMs: Long) {
        val mp = previewPlayer ?: return
        if (isPreviewPreparing || previewDurationMs <= 0L) return
        val clamped = targetPosMs.coerceIn(0L, previewDurationMs)
        try {
            mp.seekTo(clamped.toInt())
            previewCurrentPositionMs = clamped
        } catch (_: Exception) {
            clearPreviewState(releasePlayer = true)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.startLiveShazamRecognition(context, boostMode = latestBoostEnabled)
        } else {
            Toast.makeText(context, "Microphone permission is required to listen", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestMicListening() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.startLiveShazamRecognition(context, boostMode = isBoostEnabled)
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun runSoundtrackSearch(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return
        viewModel.loadSoundtracks(query)
    }

    LaunchedEffect(videoTitle) {
        viewModel.loadSoundtracks(videoTitle)
    }

    // Polling loop for audio preview playback progress bar
    LaunchedEffect(playingPreviewUrl, isPreviewPlaying, isPreviewPreparing) {
        while (playingPreviewUrl != null && isPreviewPlaying && !isPreviewPreparing) {
            try {
                previewPlayer?.let { mp ->
                    if (mp.isPlaying) {
                        previewCurrentPositionMs = mp.currentPosition.toLong().coerceAtLeast(0L)
                        val dur = mp.duration.toLong()
                        if (dur > 0L) previewDurationMs = dur
                    }
                }
            } catch (_: Exception) {
                // Ignore transient state errors while polling
            }
            delay(200L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            clearPreviewState(releasePlayer = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            stopAudioPreview()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = FamPlayerMonochrome.Surface1.copy(alpha = 0.96f),
        scrimColor = Color.Black.copy(alpha = 0.35f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(FamPlayerMonochrome.Handle),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = FamPlayerMonochrome.Surface2,
                        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_soundtrack_custom),
                                contentDescription = null,
                                tint = FamPlayerMonochrome.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Shazam & Soundtracks",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            letterSpacing = (-0.3).sp,
                            color = FamPlayerMonochrome.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "High-Gain Audio Boost • 30s Preview",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = FamPlayerMonochrome.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                IconButton(
                    onClick = {
                        stopAudioPreview()
                        onDismiss()
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = FamPlayerMonochrome.Silver,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // Sleek Monochrome Pill Tab Selector
            MonochromeTabSelector(
                selectedTab = selectedTab,
                onSelectTab = { index ->
                    if (selectedTab != index) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedTab = index
                    }
                },
            )

            // Tab Content
            when (selectedTab) {
                0 -> {
                    ShazamLiveRecognitionView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        state = shazamState,
                        hasVideoUri = videoUri != null,
                        isBoostEnabled = isBoostEnabled,
                        onToggleBoost = { enabled ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isBoostEnabled = enabled
                        },
                        playingPreviewUrl = playingPreviewUrl,
                        isPreviewPlaying = isPreviewPlaying,
                        isPreviewPreparing = isPreviewPreparing,
                        onPlayPreview = { url, trackTitle, artist, coverUrl ->
                            playAudioPreview(url, trackTitle, artist, coverUrl)
                        },
                        onPauseResumePreview = { pauseResumeAudioPreview() },
                        onRecognizeVideoScene = {
                            if (videoUri != null) {
                                viewModel.startVideoAudioShazamRecognition(
                                    context = context,
                                    videoUri = videoUri,
                                    positionMs = currentPositionMs,
                                    boostMode = isBoostEnabled,
                                )
                            } else {
                                requestMicListening()
                            }
                        },
                        onRescanWithBoost = {
                            isBoostEnabled = true
                            if (videoUri != null) {
                                viewModel.startVideoAudioShazamRecognition(
                                    context = context,
                                    videoUri = videoUri,
                                    positionMs = currentPositionMs,
                                    boostMode = true,
                                )
                            } else {
                                requestMicListening()
                            }
                        },
                        onStartMicListening = { requestMicListening() },
                        onReset = {
                            stopAudioPreview()
                            viewModel.resetShazamState()
                        },
                    )
                }

                1 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Search Bar
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = TextStyle(
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = FamPlayerMonochrome.White,
                            ),
                            placeholder = {
                                Text(
                                    text = "Search movie soundtrack or song...",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 13.5.sp,
                                    color = FamPlayerMonochrome.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = FamPlayerMonochrome.Muted,
                                    modifier = Modifier.size(19.dp),
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(end = 4.dp),
                                    ) {
                                        IconButton(
                                            onClick = { searchQuery = "" },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Clear search",
                                                tint = FamPlayerMonochrome.Muted,
                                                modifier = Modifier.size(17.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = { runSoundtrackSearch(searchQuery) },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Search,
                                                contentDescription = "Search",
                                                tint = FamPlayerMonochrome.White,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { runSoundtrackSearch(searchQuery) },
                            ),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = FamPlayerMonochrome.White,
                                unfocusedBorderColor = FamPlayerMonochrome.BorderSubtle,
                                focusedTextColor = FamPlayerMonochrome.White,
                                unfocusedTextColor = FamPlayerMonochrome.White,
                                cursorColor = FamPlayerMonochrome.White,
                                focusedContainerColor = FamPlayerMonochrome.Surface2,
                                unfocusedContainerColor = FamPlayerMonochrome.Surface2,
                            ),
                        )

                        when (val s = soundtrackState) {
                            is SoundtrackUiState.Loading -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(240.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            color = FamPlayerMonochrome.White,
                                            trackColor = FamPlayerMonochrome.Surface3,
                                            strokeWidth = 3.dp,
                                            modifier = Modifier.size(34.dp),
                                        )
                                        Text(
                                            text = "Finding official soundtracks and songs...",
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 13.sp,
                                            color = FamPlayerMonochrome.Muted,
                                        )
                                    }
                                }
                            }

                            is SoundtrackUiState.Error -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(240.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.padding(horizontal = 20.dp),
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = FamPlayerMonochrome.Surface2,
                                            border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                                            modifier = Modifier.size(48.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Filled.Audiotrack,
                                                    contentDescription = null,
                                                    tint = FamPlayerMonochrome.Muted,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            text = s.message,
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 13.sp,
                                            color = FamPlayerMonochrome.Muted,
                                            textAlign = TextAlign.Center,
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                runSoundtrackSearch(searchQuery.ifBlank { videoTitle })
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = FamPlayerMonochrome.Surface2,
                                                contentColor = FamPlayerMonochrome.White,
                                            ),
                                            border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = FamPlayerMonochrome.White,
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Try Again",
                                                fontFamily = JioHotstarFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                color = FamPlayerMonochrome.White,
                                            )
                                        }
                                    }
                                }
                            }

                            is SoundtrackUiState.Success -> {
                                val distinctTracks = remember(s.tracks) { s.tracks.distinctBy { it.id } }
                                if (distinctTracks.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(240.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Audiotrack,
                                                contentDescription = null,
                                                tint = FamPlayerMonochrome.Muted,
                                                modifier = Modifier.size(30.dp),
                                            )
                                            Text(
                                                text = "No soundtracks found",
                                                fontFamily = JioHotstarFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                color = FamPlayerMonochrome.White,
                                            )
                                            Text(
                                                text = "Try searching by movie or song title",
                                                fontFamily = JioHotstarFontFamily,
                                                fontSize = 12.sp,
                                                color = FamPlayerMonochrome.Muted,
                                            )
                                        }
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 340.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        itemsIndexed(
                                            items = distinctTracks,
                                            key = { index, track -> "${track.id}_$index" },
                                        ) { _, track ->
                                            val previewUrl = track.previewUrl
                                            val isCurrentTrack = !previewUrl.isNullOrBlank() &&
                                                playingPreviewUrl == previewUrl
                                            SoundtrackItemRow(
                                                track = track,
                                                isPlaying = isCurrentTrack && isPreviewPlaying,
                                                isPreparing = isCurrentTrack && isPreviewPreparing,
                                                onPlayClick = {
                                                    if (!previewUrl.isNullOrBlank()) {
                                                        playAudioPreview(
                                                            url = previewUrl,
                                                            title = track.title,
                                                            artist = track.artist,
                                                            coverUrl = track.coverUrl,
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            SoundtrackUiState.Idle -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(200.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Search a movie or track title",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 13.sp,
                                        color = FamPlayerMonochrome.Muted,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Shared Floating "Now Previewing" Audio Player Bar (visible on both tabs)
            AnimatedVisibility(visible = playingPreviewUrl != null && previewTrackInfo != null) {
                previewTrackInfo?.let { info ->
                    NowPreviewingBar(
                        info = info,
                        isPlaying = isPreviewPlaying,
                        isPreparing = isPreviewPreparing,
                        positionMs = previewCurrentPositionMs,
                        durationMs = previewDurationMs,
                        onPauseResume = { pauseResumeAudioPreview() },
                        onStop = { stopAudioPreview() },
                        onSeek = { targetPos -> seekAudioPreview(targetPos) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MonochromeTabSelector(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = FamPlayerMonochrome.Surface2,
        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MonochromeTabPill(
                label = "Shazam Audio",
                icon = Icons.Filled.Bolt,
                selected = selectedTab == 0,
                onClick = { onSelectTab(0) },
                modifier = Modifier.weight(1f),
            )
            MonochromeTabPill(
                label = "Movie Soundtracks",
                icon = Icons.Filled.Movie,
                selected = selectedTab == 1,
                onClick = { onSelectTab(1) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MonochromeTabPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) FamPlayerMonochrome.White else Color.Transparent,
        animationSpec = spring(stiffness = 500f),
        label = "tabPillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.Silver,
        animationSpec = spring(stiffness = 500f),
        label = "tabPillFg",
    )

    Surface(
        shape = CircleShape,
        color = bg,
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontFamily = JioHotstarFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.5.sp,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ShazamLiveRecognitionView(
    state: ShazamRecognitionUiState,
    hasVideoUri: Boolean,
    isBoostEnabled: Boolean,
    onToggleBoost: (Boolean) -> Unit,
    playingPreviewUrl: String?,
    isPreviewPlaying: Boolean,
    isPreviewPreparing: Boolean,
    onPlayPreview: (String, String, String, String?) -> Unit,
    onPauseResumePreview: () -> Unit,
    onRecognizeVideoScene: () -> Unit,
    onRescanWithBoost: () -> Unit,
    onStartMicListening: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val infiniteTransition = rememberInfiniteTransition(label = "RadarTransition")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "PulseScale",
    )
    val outerPulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.42f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "OuterPulseScale",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (state is ShazamRecognitionUiState.Success) Arrangement.Top else Arrangement.Center,
    ) {
        when (state) {
            is ShazamRecognitionUiState.Idle -> {
                Spacer(modifier = Modifier.height(6.dp))

                // Monochrome Radar Tap Target
                Box(
                    modifier = Modifier.size(138.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(134.dp)
                            .clip(CircleShape)
                            .border(
                                width = 1.dp,
                                color = FamPlayerMonochrome.White.copy(alpha = 0.08f),
                                shape = CircleShape,
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .size(114.dp)
                            .clip(CircleShape)
                            .background(FamPlayerMonochrome.Surface2)
                            .border(
                                width = 0.8.dp,
                                color = FamPlayerMonochrome.White.copy(alpha = 0.16f),
                                shape = CircleShape,
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        FamPlayerMonochrome.White,
                                        FamPlayerMonochrome.Silver,
                                    ),
                                ),
                            )
                            .clickable {
                                if (hasVideoUri) onRecognizeVideoScene() else onStartMicListening()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_soundtrack_custom),
                            contentDescription = "Tap to Shazam",
                            tint = FamPlayerMonochrome.InkOnWhite,
                            modifier = Modifier.size(44.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Identify Playing Music",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    letterSpacing = (-0.2).sp,
                    color = FamPlayerMonochrome.White,
                )
                Text(
                    text = if (hasVideoUri) {
                        "Bit-for-bit audio extraction at current playback position"
                    } else {
                        "Listen through your microphone to identify nearby music"
                    },
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.5.sp,
                    color = FamPlayerMonochrome.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )

                Spacer(modifier = Modifier.height(14.dp))

                // High-Gain Audio Boost Toggle Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = FamPlayerMonochrome.Surface2,
                    border = BorderStroke(
                        0.7.dp,
                        if (isBoostEnabled) {
                            FamPlayerMonochrome.White.copy(alpha = 0.22f)
                        } else {
                            FamPlayerMonochrome.BorderSubtle
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onToggleBoost(!isBoostEnabled) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isBoostEnabled) {
                                            FamPlayerMonochrome.White
                                        } else {
                                            FamPlayerMonochrome.Surface3
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = null,
                                    tint = if (isBoostEnabled) {
                                        FamPlayerMonochrome.InkOnWhite
                                    } else {
                                        FamPlayerMonochrome.Muted
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = "Dynamic Audio Boost (+18dB AGC)",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = FamPlayerMonochrome.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Amplifies quiet background music & isolates speech",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 11.sp,
                                    color = FamPlayerMonochrome.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Switch(
                            checked = isBoostEnabled,
                            onCheckedChange = onToggleBoost,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = FamPlayerMonochrome.InkOnWhite,
                                checkedTrackColor = FamPlayerMonochrome.White,
                                checkedBorderColor = FamPlayerMonochrome.White,
                                uncheckedThumbColor = FamPlayerMonochrome.Silver,
                                uncheckedTrackColor = FamPlayerMonochrome.Surface3,
                                uncheckedBorderColor = FamPlayerMonochrome.BorderSubtle,
                            ),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (hasVideoUri) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = onRecognizeVideoScene,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FamPlayerMonochrome.White,
                                contentColor = FamPlayerMonochrome.InkOnWhite,
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = FamPlayerMonochrome.InkOnWhite,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Shazam Scene",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = FamPlayerMonochrome.InkOnWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        OutlinedButton(
                            onClick = onStartMicListening,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = FamPlayerMonochrome.Surface2,
                                contentColor = FamPlayerMonochrome.White,
                            ),
                            border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = FamPlayerMonochrome.White,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Mic Listen",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = FamPlayerMonochrome.White,
                                maxLines = 1,
                            )
                        }
                    }
                } else {
                    Button(
                        onClick = onStartMicListening,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FamPlayerMonochrome.White,
                            contentColor = FamPlayerMonochrome.InkOnWhite,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                            tint = FamPlayerMonochrome.InkOnWhite,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Listen with Microphone",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = FamPlayerMonochrome.InkOnWhite,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }

            is ShazamRecognitionUiState.Listening -> {
                val amp = state.amplitude.coerceIn(0f, 1f)
                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier.size(160.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(110.dp)
                            .scale(outerPulseScale + amp * 0.12f)
                            .clip(CircleShape)
                            .background(FamPlayerMonochrome.White.copy(alpha = 0.06f))
                            .border(
                                width = 0.8.dp,
                                color = FamPlayerMonochrome.White.copy(alpha = 0.16f),
                                shape = CircleShape,
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .scale(pulseScale + amp * 0.08f)
                            .clip(CircleShape)
                            .background(FamPlayerMonochrome.White.copy(alpha = 0.14f)),
                    )
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        FamPlayerMonochrome.White,
                                        FamPlayerMonochrome.Silver,
                                    ),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = "Listening",
                            tint = FamPlayerMonochrome.InkOnWhite,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Listening to audio...",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = FamPlayerMonochrome.White,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Sampling audio fingerprint with ShazamKit Engine",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.5.sp,
                    color = FamPlayerMonochrome.Muted,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            is ShazamRecognitionUiState.Analyzing -> {
                Spacer(modifier = Modifier.height(24.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(46.dp),
                    color = FamPlayerMonochrome.White,
                    trackColor = FamPlayerMonochrome.Surface3,
                    strokeWidth = 3.dp,
                )
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "Extracting Audio & Querying Shazam...",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    color = FamPlayerMonochrome.White,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Normalized with dynamic gain boost • Matching global music catalog",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.5.sp,
                    color = FamPlayerMonochrome.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(modifier = Modifier.height(24.dp))
            }

            is ShazamRecognitionUiState.Success -> {
                val track = state.track
                var showMoreMenu by remember { mutableStateOf(false) }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 1. Hero Album Art with Floating Share Button
                    Box(
                        modifier = Modifier
                            .size(196.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(FamPlayerMonochrome.Surface2)
                            .border(
                                width = 0.7.dp,
                                color = FamPlayerMonochrome.BorderSubtle,
                                shape = RoundedCornerShape(20.dp),
                            ),
                        contentAlignment = Alignment.BottomEnd,
                    ) {
                        if (!track.coverUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = track.coverUrl,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                FamPlayerMonochrome.Surface2,
                                                FamPlayerMonochrome.Surface3,
                                            ),
                                        ),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Audiotrack,
                                    contentDescription = null,
                                    tint = FamPlayerMonochrome.Silver,
                                    modifier = Modifier.size(62.dp),
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = FamPlayerMonochrome.Surface1.copy(alpha = 0.85f),
                            border = BorderStroke(0.8.dp, FamPlayerMonochrome.White.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .padding(10.dp)
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable {
                                    val shareUrl = track.shareUrl ?: track.appleMusicUrl ?: "https://www.shazam.com"
                                    shareTrackSafely(context, track.title, track.subtitle, shareUrl)
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = "Share",
                                    tint = FamPlayerMonochrome.White,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 2. Song Title & Artist Heading
                    Text(
                        text = track.title,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        color = FamPlayerMonochrome.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                val searchUrl = "https://www.google.com/search?q=${Uri.encode("${track.subtitle} artist")}"
                                openUrlSafely(context, searchUrl)
                            }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = track.subtitle,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = FamPlayerMonochrome.Silver,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = FamPlayerMonochrome.Muted,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Metadata line
                    val metadataParts = listOfNotNull(
                        track.shazamCount?.takeIf { it.isNotBlank() }?.let { "$it Shazams" },
                        track.genre?.takeIf { it.isNotBlank() },
                        track.releaseDate?.take(4)?.takeIf { it.isNotBlank() },
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_soundtrack_custom),
                            contentDescription = null,
                            tint = FamPlayerMonochrome.Silver,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = if (metadataParts.isNotEmpty()) metadataParts.joinToString(" • ") else "Recognized Track",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = FamPlayerMonochrome.Muted,
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // 3. Action Bar: Primary Apple Music Pill, Overflow Menu, Circular Preview Control
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = {
                                val url = track.appleMusicUrl ?: track.spotifyUrl ?: track.youtubeSearchUrl
                                openUrlSafely(context, url)
                            },
                            shape = RoundedCornerShape(26.dp),
                            color = FamPlayerMonochrome.White,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(FamPlayerMonochrome.InkOnWhite),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Audiotrack,
                                        contentDescription = null,
                                        tint = FamPlayerMonochrome.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                Column {
                                    Text(
                                        text = "Open in Apple Music",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = FamPlayerMonochrome.InkOnWhite,
                                    )
                                    Text(
                                        text = "Stream full track",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 10.sp,
                                        color = FamPlayerMonochrome.InkOnWhite.copy(alpha = 0.65f),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Box {
                            Surface(
                                shape = CircleShape,
                                color = FamPlayerMonochrome.Surface2,
                                border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .clickable { showMoreMenu = true },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "More Options",
                                        tint = FamPlayerMonochrome.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                                shape = RoundedCornerShape(14.dp),
                                containerColor = FamPlayerMonochrome.Surface2,
                                border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Open in YouTube",
                                            fontFamily = JioHotstarFontFamily,
                                            color = FamPlayerMonochrome.White,
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        openUrlSafely(context, track.youtubeSearchUrl)
                                    },
                                )
                                val spotifyUrl = track.spotifyUrl
                                if (!spotifyUrl.isNullOrBlank()) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Open in Spotify",
                                                fontFamily = JioHotstarFontFamily,
                                                color = FamPlayerMonochrome.White,
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            openUrlSafely(context, spotifyUrl)
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Copy Song Name",
                                            fontFamily = JioHotstarFontFamily,
                                            color = FamPlayerMonochrome.White,
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        clipboardManager.setText(AnnotatedString("${track.title} - ${track.subtitle}"))
                                        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                                    },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        val previewUrl = track.previewUrl
                        val hasPreview = !previewUrl.isNullOrBlank()
                        val isThisTrackCurrent = hasPreview && playingPreviewUrl == previewUrl
                        val isThisPreviewPlaying = isThisTrackCurrent && isPreviewPlaying
                        val isThisPreviewPreparing = isThisTrackCurrent && isPreviewPreparing

                        Surface(
                            shape = CircleShape,
                            color = when {
                                !hasPreview -> FamPlayerMonochrome.Surface2
                                isThisPreviewPlaying -> FamPlayerMonochrome.White
                                else -> FamPlayerMonochrome.Surface3
                            },
                            border = BorderStroke(
                                0.7.dp,
                                when {
                                    isThisPreviewPlaying -> FamPlayerMonochrome.White
                                    else -> FamPlayerMonochrome.BorderSubtle
                                },
                            ),
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .clickable(enabled = hasPreview && !isThisPreviewPreparing) {
                                    if (isThisTrackCurrent) {
                                        onPauseResumePreview()
                                    } else if (previewUrl != null) {
                                        onPlayPreview(previewUrl, track.title, track.subtitle, track.coverUrl)
                                    }
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isThisPreviewPreparing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = FamPlayerMonochrome.White,
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isThisPreviewPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = when {
                                            !hasPreview -> "Preview unavailable"
                                            isThisPreviewPlaying -> "Pause Preview"
                                            else -> "Play Preview"
                                        },
                                        tint = when {
                                            !hasPreview -> FamPlayerMonochrome.Disabled
                                            isThisPreviewPlaying -> FamPlayerMonochrome.InkOnWhite
                                            else -> FamPlayerMonochrome.White
                                        },
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // 4. "Song Details" Section Card
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = FamPlayerMonochrome.Surface2,
                        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Song Details",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = FamPlayerMonochrome.White,
                            )

                            val albumName = track.album?.takeIf { it.isNotBlank() }
                            val releaseDateStr = track.releaseDate?.takeIf { it.isNotBlank() }
                            val labelStr = track.label?.takeIf { it.isNotBlank() }

                            val summaryText = buildString {
                                append(track.title)
                                if (releaseDateStr != null) append(" was released on $releaseDateStr")
                                if (labelStr != null) {
                                    append(if (releaseDateStr != null) " by $labelStr" else " via $labelStr")
                                }
                                if (albumName != null) append(" on the album $albumName")
                                append(".")
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = summaryText,
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.5.sp,
                                color = FamPlayerMonochrome.Muted,
                                lineHeight = 18.sp,
                            )

                            if (albumName != null || releaseDateStr != null || labelStr != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                if (albumName != null) {
                                    DetailRow(label = "Album", value = albumName)
                                }
                                if (releaseDateStr != null) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    DetailRow(label = "Release Date", value = releaseDateStr)
                                }
                                if (labelStr != null) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    DetailRow(label = "Label", value = labelStr)
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(
                                thickness = 0.7.dp,
                                color = FamPlayerMonochrome.BorderSubtle.copy(alpha = 0.75f),
                            )
                            Spacer(modifier = Modifier.height(14.dp))

                            // Audio Characteristic Meters
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = FamPlayerMonochrome.Surface3,
                                    border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            text = "BPM",
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 11.5.sp,
                                            color = FamPlayerMonochrome.Muted,
                                        )
                                        Text(
                                            text = "${track.bpm}",
                                            style = TextStyle(
                                                fontFamily = JioHotstarFontFamily,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = FamPlayerMonochrome.White,
                                        )
                                    }
                                }

                                CharacteristicMeterBar(
                                    label = "Melodicness",
                                    value = track.melodicness,
                                    infoExplanation = "Ratio of melodic pitches to percussive elements",
                                    context = context,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CharacteristicMeterBar(
                                    label = "Acousticness",
                                    value = track.acousticness,
                                    infoExplanation = "Confidence measure whether the track is acoustic",
                                    context = context,
                                    modifier = Modifier.weight(1f),
                                )
                                CharacteristicMeterBar(
                                    label = "Valence",
                                    value = track.valence,
                                    infoExplanation = "Musical positiveness conveyed by track (happy vs sad)",
                                    context = context,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CharacteristicMeterBar(
                                    label = "Danceability",
                                    value = track.danceability,
                                    infoExplanation = "How suitable a track is for dancing based on tempo & beat strength",
                                    context = context,
                                    modifier = Modifier.weight(1f),
                                )
                                CharacteristicMeterBar(
                                    label = "Energy",
                                    value = track.energy,
                                    infoExplanation = "Perceptual measure of intensity, activity, and loudness",
                                    context = context,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Surface(
                                onClick = {
                                    val shareUrl = track.shareUrl ?: track.appleMusicUrl ?: "https://www.shazam.com"
                                    openUrlSafely(context, shareUrl)
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = FamPlayerMonochrome.Surface3,
                                border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "More Details",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = FamPlayerMonochrome.White,
                                    )
                                }
                            }
                        }
                    }

                    // Lyrics Preview (if available)
                    if (track.lyrics.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = FamPlayerMonochrome.Surface2,
                            border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "LYRICS PREVIEW",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp,
                                    color = FamPlayerMonochrome.Silver,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = track.lyrics.take(3).joinToString("\n"),
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 13.sp,
                                    color = FamPlayerMonochrome.White,
                                    lineHeight = 19.sp,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedButton(
                        onClick = onReset,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = FamPlayerMonochrome.Surface2,
                            contentColor = FamPlayerMonochrome.White,
                        ),
                        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = FamPlayerMonochrome.White,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Shazam Another Scene",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = FamPlayerMonochrome.White,
                        )
                    }
                }
            }

            is ShazamRecognitionUiState.Error -> {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = CircleShape,
                    color = FamPlayerMonochrome.Surface2,
                    border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                    modifier = Modifier.size(68.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = FamPlayerMonochrome.Silver,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "No Song Detected",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = FamPlayerMonochrome.White,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = state.message,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.5.sp,
                    color = FamPlayerMonochrome.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )

                Spacer(modifier = Modifier.height(16.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (hasVideoUri) {
                        Button(
                            onClick = onRescanWithBoost,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FamPlayerMonochrome.White,
                                contentColor = FamPlayerMonochrome.InkOnWhite,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = FamPlayerMonochrome.InkOnWhite,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Re-scan with High Boost (+18dB)",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = FamPlayerMonochrome.InkOnWhite,
                            )
                        }

                        OutlinedButton(
                            onClick = onStartMicListening,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = FamPlayerMonochrome.Surface2,
                                contentColor = FamPlayerMonochrome.White,
                            ),
                            border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = FamPlayerMonochrome.White,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Use Microphone",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = FamPlayerMonochrome.White,
                            )
                        }
                    } else {
                        Button(
                            onClick = onStartMicListening,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FamPlayerMonochrome.White,
                                contentColor = FamPlayerMonochrome.InkOnWhite,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                                tint = FamPlayerMonochrome.InkOnWhite,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Use Microphone",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = FamPlayerMonochrome.InkOnWhite,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun NowPreviewingBar(
    info: ShazamPreviewInfo,
    isPlaying: Boolean,
    isPreparing: Boolean,
    positionMs: Long,
    durationMs: Long,
    onPauseResume: () -> Unit,
    onStop: () -> Unit,
    onSeek: (Long) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = FamPlayerMonochrome.SurfaceElevated,
        border = BorderStroke(0.7.dp, FamPlayerMonochrome.White.copy(alpha = 0.18f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (!info.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = info.coverUrl,
                            contentDescription = info.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(FamPlayerMonochrome.Surface2),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Audiotrack,
                                contentDescription = null,
                                tint = FamPlayerMonochrome.Silver,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isPreparing) "LOADING PREVIEW" else "NOW PREVIEWING",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                            color = FamPlayerMonochrome.Muted,
                            maxLines = 1,
                        )
                        Text(
                            text = info.title,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = FamPlayerMonochrome.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = info.artist,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 11.sp,
                            color = FamPlayerMonochrome.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = FamPlayerMonochrome.Surface2,
                    border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                ) {
                    Text(
                        text = "30s",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FamPlayerMonochrome.Silver,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    shape = CircleShape,
                    color = FamPlayerMonochrome.White,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !isPreparing, onClick = onPauseResume),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isPreparing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = FamPlayerMonochrome.InkOnWhite,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = FamPlayerMonochrome.InkOnWhite,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onStop,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close Preview",
                        tint = FamPlayerMonochrome.Muted,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }

            // Progress indicator with tabular time labels
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = formatMillis(positionMs),
                    style = TextStyle(
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = FamPlayerMonochrome.Muted,
                )

                val progressFraction = if (durationMs > 0L) {
                    (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }

                var barWidthPx by remember { mutableFloatStateOf(1f) }

                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .weight(1f)
                        .height(14.dp)
                        .padding(vertical = 5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                        .pointerInput(durationMs, isPreparing) {
                            detectTapGestures { offset ->
                                if (!isPreparing && barWidthPx > 0f && durationMs > 0L) {
                                    val fraction = (offset.x / barWidthPx).coerceIn(0f, 1f)
                                    val targetMs = (fraction * durationMs).toLong()
                                    onSeek(targetMs)
                                }
                            }
                        },
                    color = FamPlayerMonochrome.White,
                    trackColor = FamPlayerMonochrome.White.copy(alpha = 0.18f),
                )

                Text(
                    text = formatMillis(durationMs),
                    style = TextStyle(
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = FamPlayerMonochrome.Muted,
                )
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontSize = 12.sp,
            color = FamPlayerMonochrome.Muted,
        )
        Text(
            text = value,
            fontFamily = JioHotstarFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = FamPlayerMonochrome.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(start = 16.dp),
        )
    }
}

@Composable
private fun CharacteristicMeterBar(
    label: String,
    value: Float,
    infoExplanation: String,
    context: Context,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                fontFamily = JioHotstarFontFamily,
                fontSize = 11.5.sp,
                color = FamPlayerMonochrome.Muted,
            )
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = "$label info",
                tint = FamPlayerMonochrome.Muted,
                modifier = Modifier
                    .size(13.dp)
                    .clickable {
                        Toast.makeText(context, "$label: $infoExplanation", Toast.LENGTH_SHORT).show()
                    },
            )
        }

        Spacer(modifier = Modifier.height(5.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(FamPlayerMonochrome.Surface3),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction = value.coerceIn(0.05f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                FamPlayerMonochrome.Silver,
                                FamPlayerMonochrome.White,
                            ),
                        ),
                    ),
            )
        }
    }
}

@Composable
private fun SoundtrackItemRow(
    track: SoundtrackItem,
    isPlaying: Boolean,
    isPreparing: Boolean,
    onPlayClick: () -> Unit,
) {
    val context = LocalContext.current
    val preview = track.previewUrl
    val hasPreview = !preview.isNullOrBlank()
    val cover = track.coverUrl
    val webUrl = track.spotifyUrl ?: track.youtubeUrl

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = FamPlayerMonochrome.Surface2,
        border = BorderStroke(
            0.7.dp,
            if (isPlaying || isPreparing) {
                FamPlayerMonochrome.White.copy(alpha = 0.55f)
            } else {
                FamPlayerMonochrome.BorderSubtle
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Album Art
            if (!cover.isNullOrBlank()) {
                AsyncImage(
                    model = cover,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(FamPlayerMonochrome.Surface3),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Audiotrack,
                        contentDescription = null,
                        tint = FamPlayerMonochrome.Silver,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = track.title,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = FamPlayerMonochrome.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    color = FamPlayerMonochrome.Silver,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val album = track.album
                if (!album.isNullOrBlank()) {
                    Text(
                        text = album,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.sp,
                        color = FamPlayerMonochrome.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Preview Play / Pause Button (properly disabled when previewUrl is null/blank)
            Surface(
                shape = CircleShape,
                color = when {
                    !hasPreview -> FamPlayerMonochrome.Surface2
                    isPlaying -> FamPlayerMonochrome.White
                    else -> FamPlayerMonochrome.Surface3
                },
                border = BorderStroke(
                    0.7.dp,
                    if (isPlaying) FamPlayerMonochrome.White else FamPlayerMonochrome.BorderSubtle,
                ),
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable(enabled = hasPreview && !isPreparing, onClick = onPlayClick),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isPreparing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = FamPlayerMonochrome.White,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = when {
                                !hasPreview -> "Preview unavailable"
                                isPlaying -> "Pause Preview"
                                else -> "Play Preview"
                            },
                            tint = when {
                                !hasPreview -> FamPlayerMonochrome.Disabled
                                isPlaying -> FamPlayerMonochrome.InkOnWhite
                                else -> FamPlayerMonochrome.White
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Open in External / Web
            if (!webUrl.isNullOrBlank()) {
                IconButton(
                    onClick = { openUrlSafely(context, webUrl) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.OpenInNew,
                        contentDescription = "Open",
                        tint = FamPlayerMonochrome.Muted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
