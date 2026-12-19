package dev.roxy.kryptonplayer.core.ui.components

import android.content.res.Resources
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * AnimatedStickerImage: Off-main-thread animated WebP/GIF sticker renderer using
 * Android's hardware-accelerated AnimatedImageDrawable (API 28+) with raw-byte caching
 * so opening the Settings Hub never blocks the UI thread during navigation transitions.
 */
@Composable
fun AnimatedStickerImage(
    @DrawableRes resId: Int,
    modifier: Modifier = Modifier,
    size: Dp = 110.dp,
    scaleType: ImageView.ScaleType = ImageView.ScaleType.FIT_CENTER,
    contentDescription: String? = null
) {
    val context = LocalContext.current
    var decodedDrawable by remember(resId) { mutableStateOf<Drawable?>(null) }
    var isResumed by remember { mutableStateOf(true) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { isResumed = true }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { isResumed = false }

    LaunchedEffect(resId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val resources = context.applicationContext.resources
            val drawable = withContext(Dispatchers.IO) {
                runCatching {
                    Api28StickerHelper.decodeAnimatedDrawable(resources, resId)
                }.getOrNull()
            }
            decodedDrawable = drawable
        }
    }

    val sizeModifier = if (size != Dp.Unspecified) Modifier.size(size) else Modifier
    Box(
        modifier = modifier
            .then(sizeModifier)
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                ImageView(ctx).apply {
                    this.scaleType = scaleType
                    contentDescription?.let { this.contentDescription = it }
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                        setImageResource(resId)
                    } else {
                        decodedDrawable?.let { bindAndControl(this, resId, it, isResumed) }
                    }
                }
            },
            update = { imageView ->
                if (imageView.scaleType != scaleType) {
                    imageView.scaleType = scaleType
                }
                contentDescription?.let { imageView.contentDescription = it }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val target = decodedDrawable
                    if (target != null) {
                        bindAndControl(imageView, resId, target, isResumed)
                    }
                } else if ((imageView.tag as? Int) != resId) {
                    imageView.tag = resId
                    imageView.setImageResource(resId)
                }
            },
            onRelease = { imageView ->
                val drawable = imageView.drawable
                if (drawable is Animatable) {
                    drawable.stop()
                }
                imageView.setImageDrawable(null)
                imageView.tag = null
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun bindAndControl(
    imageView: ImageView,
    @DrawableRes resId: Int,
    target: Drawable,
    running: Boolean,
) {
    if ((imageView.tag as? Int) != resId || imageView.drawable !== target) {
        val prev = imageView.drawable
        if (prev is Animatable) prev.stop()
        imageView.tag = resId
        imageView.setImageDrawable(target)
    }
    if (target is Animatable) {
        if (running && !target.isRunning) {
            target.start()
        } else if (!running && target.isRunning) {
            target.stop()
        }
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private object Api28StickerHelper {
    private val rawBytesCache = ConcurrentHashMap<Int, ByteArray>()

    fun decodeAnimatedDrawable(resources: Resources, @DrawableRes resId: Int): Drawable {
        val bytes = rawBytesCache.getOrPut(resId) {
            resources.openRawResource(resId).use { it.readBytes() }
        }
        val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
        val drawable = ImageDecoder.decodeDrawable(source)
        if (drawable is AnimatedImageDrawable) {
            drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        }
        return drawable
    }
}
