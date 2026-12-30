package dev.roxy.kryptonplayer.settings.screens.modules

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR

/**
 * Lightweight muted looping `.webm` video sticker rendered inside a clipped [TextureView].
 * Never steals audio focus and cleanly falls back to a minimal icon if decode fails.
 */
@Composable
internal fun ModuleStickerVideo(
    @RawRes rawRes: Int,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    borderWidth: Dp = 0.75.dp,
    borderColor: Color = Color.White.copy(alpha = 0.10f),
    backgroundColor: Color = Color(0xFF1F2026),
    @androidx.annotation.DrawableRes fallbackIconRes: Int = SettingsR.drawable.mochy10_puzzle,
    fallbackIconTint: Color = Color(0xFFF2D14B),
) {
    val context = LocalContext.current
    var isReady by remember(rawRes) { mutableStateOf(false) }
    var failed by remember(rawRes) { mutableStateOf(false) }

    val holder = remember(rawRes) { StickerPlayerHolder() }

    DisposableEffect(holder) {
        onDispose {
            holder.release()
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(borderWidth, borderColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (!failed) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (isReady) 1f else 0f },
                factory = { viewContext ->
                    TextureView(viewContext).apply {
                        isOpaque = false
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(
                                surfaceTexture: SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) {
                                holder.attachAndPlay(
                                    context = context.applicationContext,
                                    textureView = this@apply,
                                    surfaceTexture = surfaceTexture,
                                    rawRes = rawRes,
                                    onReady = { isReady = true },
                                    onError = { failed = true },
                                )
                            }

                            override fun onSurfaceTextureSizeChanged(
                                surfaceTexture: SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) {
                                holder.applyCenterCrop(this@apply)
                            }

                            override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                                isReady = false
                                holder.release()
                                return true
                            }

                            override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
                        }
                    }
                },
            )
        }

        if (!isReady || failed) {
            Icon(
                painter = painterResource(fallbackIconRes),
                contentDescription = null,
                tint = fallbackIconTint,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

private class StickerPlayerHolder {
    private var mediaPlayer: MediaPlayer? = null
    private var surface: Surface? = null
    private var videoWidth: Int = 0
    private var videoHeight: Int = 0

    fun attachAndPlay(
        context: android.content.Context,
        textureView: TextureView,
        surfaceTexture: SurfaceTexture,
        @RawRes rawRes: Int,
        onReady: () -> Unit,
        onError: () -> Unit,
    ) {
        release()
        val localSurface = Surface(surfaceTexture)
        surface = localSurface
        val mp = MediaPlayer()
        mediaPlayer = mp
        runCatching {
            val afd = runCatching { context.resources.openRawResourceFd(rawRes) }.getOrNull()
            if (afd != null) {
                afd.use {
                    mp.setDataSource(it.fileDescriptor, it.startOffset, it.length)
                }
            } else {
                val uri = Uri.parse("android.resource://${context.packageName}/$rawRes")
                mp.setDataSource(context, uri)
            }
            mp.setSurface(localSurface)
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            mp.setOnVideoSizeChangedListener { _, width, height ->
                videoWidth = width
                videoHeight = height
                textureView.post { applyCenterCrop(textureView) }
            }
            mp.setOnPreparedListener { player ->
                if (mediaPlayer === player) {
                    runCatching {
                        player.start()
                        onReady()
                    }.onFailure { onError() }
                }
            }
            mp.setOnErrorListener { _, _, _ ->
                onError()
                true
            }
            mp.prepareAsync()
        }.onFailure {
            release()
            onError()
        }
    }

    fun applyCenterCrop(textureView: TextureView) {
        val viewW = textureView.width.toFloat()
        val viewH = textureView.height.toFloat()
        val vidW = videoWidth.toFloat()
        val vidH = videoHeight.toFloat()
        if (viewW <= 0f || viewH <= 0f || vidW <= 0f || vidH <= 0f) return

        val scale = maxOf(viewW / vidW, viewH / vidH)
        val scaledW = vidW * scale
        val scaledH = vidH * scale
        val dx = (viewW - scaledW) / 2f
        val dy = (viewH - scaledH) / 2f

        val matrix = Matrix()
        matrix.setScale(scaledW / viewW, scaledH / viewH)
        matrix.postTranslate(dx, dy)
        textureView.setTransform(matrix)
    }

    fun release() {
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching { mp.setOnPreparedListener(null) }
            runCatching { mp.setOnErrorListener(null) }
            runCatching { mp.setOnVideoSizeChangedListener(null) }
            runCatching { mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        val s = surface
        surface = null
        if (s != null) {
            runCatching { s.release() }
        }
    }
}
