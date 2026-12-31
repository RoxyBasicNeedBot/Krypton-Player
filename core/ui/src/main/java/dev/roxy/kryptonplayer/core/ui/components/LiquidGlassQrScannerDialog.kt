package dev.roxy.kryptonplayer.core.ui.components

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import dev.roxy.kryptonplayer.core.common.extensions.isValidPlayableUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface KryptonQrPayload {
    data class WatchParty(val roomId: String, val joinUri: Uri) : KryptonQrPayload
    data class ShareLink(val shareUrl: String) : KryptonQrPayload
    data class VideoStream(val url: String) : KryptonQrPayload
    data class RawText(val text: String) : KryptonQrPayload
}

private val ROOM_CODE_REGEX = Regex("^[A-Za-z0-9_-]{4,16}$")
private val PLAYABLE_SCHEMES = setOf("tdlib", "http", "https", "rtsp", "rtmp", "rtmps", "content", "file")

fun parseKryptonQrPayload(raw: String): KryptonQrPayload {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return KryptonQrPayload.RawText("")

    val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
    val scheme = uri?.scheme?.lowercase()

    if (uri != null && (scheme == "kryptonplayer" || scheme == "nextplayer")) {
        val segments = uri.pathSegments
        if (uri.host.equals("sync", ignoreCase = true) && segments.firstOrNull() == "join") {
            val roomId = uri.lastPathSegment?.takeIf { it.isNotBlank() && it != "join" }
            if (roomId != null) {
                return KryptonQrPayload.WatchParty(roomId = roomId, joinUri = uri)
            }
        }
    }

    if (uri != null && (scheme == "http" || scheme == "https")) {
        val path = uri.path.orEmpty()
        val syncIdx = path.indexOf("/sync/join/", ignoreCase = true)
        if (syncIdx >= 0) {
            val roomId = path.substring(syncIdx + "/sync/join/".length)
                .substringBefore('/')
                .substringBefore('?')
                .trim()
            if (roomId.isNotEmpty()) {
                val targetUri = if (NetworkConfig.isWorkerHost(uri.host)) {
                    uri
                } else {
                    Uri.parse(NetworkConfig.syncJoinUrl(roomId))
                }
                return KryptonQrPayload.WatchParty(roomId = roomId, joinUri = targetUri)
            }
        }
        if (path.startsWith("/s/") && path.length > 4) {
            return KryptonQrPayload.ShareLink(shareUrl = trimmed)
        }
    }

    if (scheme != null && scheme in PLAYABLE_SCHEMES) {
        return KryptonQrPayload.VideoStream(url = trimmed)
    }

    if (ROOM_CODE_REGEX.matches(trimmed) && !trimmed.contains('.')) {
        val code = trimmed.uppercase()
        return KryptonQrPayload.WatchParty(
            roomId = code,
            joinUri = Uri.parse(NetworkConfig.syncJoinUrl(code)),
        )
    }

    return KryptonQrPayload.RawText(trimmed)
}

fun handleKryptonQrPayload(context: Context, payload: KryptonQrPayload): Boolean = when (payload) {
    is KryptonQrPayload.WatchParty -> {
        val intent = Intent(Intent.ACTION_VIEW, payload.joinUri).apply {
            setPackage(context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            Toast.makeText(context, "Unable to open Watch Party ${payload.roomId}", Toast.LENGTH_SHORT).show()
            false
        }
    }
    is KryptonQrPayload.ShareLink -> {
        launchNetworkStreamIntent(context, NetworkStreamPlayPayload(url = payload.shareUrl))
        true
    }
    is KryptonQrPayload.VideoStream -> {
        launchNetworkStreamIntent(context, NetworkStreamPlayPayload(url = payload.url))
        true
    }
    is KryptonQrPayload.RawText -> false
}

/**
 * Cherrygram/Telegram-inspired Liquid Glass QR scanner using CameraX + offline ZXing.
 * Supports Watch Party invites, direct/shared video stream URLs, torch toggle, gallery QR pick,
 * and clipboard paste fallback.
 */
@Composable
fun LiquidGlassQrScannerDialog(
    onDismiss: () -> Unit,
    onDecoded: ((KryptonQrPayload) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var torchEnabled by remember { mutableStateOf(false) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var lockedPayload by remember { mutableStateOf<KryptonQrPayload?>(null) }
    var rawTextResult by remember { mutableStateOf<String?>(null) }
    val scanConsumed = remember { AtomicBoolean(false) }

    val handleDecodedText: (String) -> Unit = { rawText ->
        val payload = parseKryptonQrPayload(rawText)
        when (payload) {
            is KryptonQrPayload.WatchParty, is KryptonQrPayload.ShareLink, is KryptonQrPayload.VideoStream -> {
                if (scanConsumed.compareAndSet(false, true)) {
                    lockedPayload = payload
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
            is KryptonQrPayload.RawText -> {
                if (payload.text.isNotBlank() && scanConsumed.compareAndSet(false, true)) {
                    rawTextResult = payload.text
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
        }
    }

    // Trigger action briefly after lock-on animation flashes green
    LaunchedEffect(lockedPayload) {
        val payload = lockedPayload ?: return@LaunchedEffect
        delay(420L)
        if (onDecoded != null) {
            onDecoded(payload)
        } else {
            when (payload) {
                is KryptonQrPayload.WatchParty -> {
                    Toast.makeText(context, "Joining Watch Party ${payload.roomId}...", Toast.LENGTH_SHORT).show()
                    handleKryptonQrPayload(context, payload)
                }
                is KryptonQrPayload.ShareLink -> {
                    val resolved = withContext(Dispatchers.IO) { resolveShareLinkMedia(payload.shareUrl) }
                    if (resolved != null) {
                        val (playUrl, title) = resolved
                        if (isValidPlayableUri(playUrl)) {
                            Toast.makeText(context, "Playing ${title ?: "shared video"}...", Toast.LENGTH_SHORT).show()
                            launchNetworkStreamIntent(
                                context,
                                NetworkStreamPlayPayload(url = playUrl, title = title),
                            )
                        } else {
                            Toast.makeText(context, "Share link expired or invalid", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(context, "Share link expired or invalid", Toast.LENGTH_SHORT).show()
                    }
                }
                is KryptonQrPayload.VideoStream -> {
                    val expMs = runCatching {
                        Uri.parse(payload.url).getQueryParameter("exp")?.toLongOrNull()
                    }.getOrNull()
                    if (expMs != null && expMs > 0L && System.currentTimeMillis() > expMs) {
                        Toast.makeText(context, "Share link expired", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Opening scanned stream...", Toast.LENGTH_SHORT).show()
                        handleKryptonQrPayload(context, payload)
                    }
                }
                is KryptonQrPayload.RawText -> Unit
            }
        }
        onDismiss()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            Toast.makeText(context, "Camera permission denied — use Gallery or Paste below", Toast.LENGTH_SHORT).show()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = withContext(Dispatchers.Default) {
                decodeQrFromGalleryUri(context, uri)
            }
            if (decoded != null) {
                handleDecodedText(decoded)
            } else {
                Toast.makeText(context, "No QR code found in selected image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val pasteFromClipboard: () -> Unit = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clipText = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        if (clipText.isBlank()) {
            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
        } else {
            handleDecodedText(clipText)
        }
    }

    // Request camera permission smoothly when opening scanner for the first time
    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Toggle torch cleanly
    LaunchedEffect(torchEnabled, cameraRef) {
        runCatching {
            cameraRef?.cameraControl?.enableTorch(torchEnabled)
        }
    }

    // Spring entrance
    val dialogEnter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        dialogEnter.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        )
    }

    // Ambient scan line & glowing bracket pulse
    val infinite = rememberInfiniteTransition(label = "qrScannerMotion")
    val scanLineProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scanLine",
    )
    val glowPulse by infinite.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glowPulse",
    )

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { cameraRef?.cameraControl?.enableTorch(false) }
            analysisExecutor.shutdown()
        }
    }

    val isLocked = lockedPayload != null
    val accentColor = if (isLocked) Color(0xFF34D399) else Color.White

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .graphicsLayer { alpha = dialogEnter.value.coerceIn(0f, 1f) },
        ) {
            if (hasCameraPermission && cameraError == null) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val previewView = PreviewView(ctx).apply {
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                        }
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                        cameraProviderFuture.addListener(
                            {
                                runCatching {
                                    val cameraProvider = cameraProviderFuture.get()
                                    val preview = Preview.Builder().build().also {
                                        it.setSurfaceProvider(previewView.surfaceProvider)
                                    }
                                    val lastDecodeMs = AtomicLong(0L)
                                    val reader = QRCodeReader()
                                    val hints = mapOf(
                                        DecodeHintType.TRY_HARDER to true,
                                        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                                    )
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                        .also { ia ->
                                            ia.setAnalyzer(analysisExecutor) { imageProxy ->
                                                try {
                                                    if (scanConsumed.get()) return@setAnalyzer
                                                    val now = System.currentTimeMillis()
                                                    if (now - lastDecodeMs.get() < 120L) return@setAnalyzer
                                                    lastDecodeMs.set(now)
                                                    val decoded = decodeQrFromImageProxy(imageProxy, reader, hints)
                                                    if (!decoded.isNullOrBlank()) {
                                                        ContextCompat.getMainExecutor(ctx).execute {
                                                            handleDecodedText(decoded)
                                                        }
                                                    }
                                                } finally {
                                                    imageProxy.close()
                                                }
                                            }
                                        }
                                    cameraProvider.unbindAll()
                                    val selector = if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                                        CameraSelector.DEFAULT_BACK_CAMERA
                                    } else {
                                        CameraSelector.DEFAULT_FRONT_CAMERA
                                    }
                                    cameraRef = cameraProvider.bindToLifecycle(
                                        lifecycleOwner,
                                        selector,
                                        preview,
                                        analysis,
                                    )
                                }.onFailure { err ->
                                    cameraError = err.message ?: "Camera unavailable on this device"
                                }
                            },
                            ContextCompat.getMainExecutor(ctx),
                        )
                        previewView
                    },
                )
            } else {
                // Dark frosted fallback when camera permission is denied or device has no camera
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF18181A), Color(0xFF070708)),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 320.dp)
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                        Text(
                            text = cameraError ?: "Camera access needed to scan QR codes",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "You can allow camera access, pick a QR screenshot from Gallery, or paste a Watch Party / stream link.",
                            color = Color.White.copy(alpha = 0.68f),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                        if (cameraError == null) {
                            Button(
                                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color.Black,
                                ),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                            ) {
                                Text("Allow Camera", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Cutout dark scrim + glowing animated viewfinder corners (Cherrygram-style)
            if (hasCameraPermission && cameraError == null) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
                ) {
                    val boxSize = min(size.width, size.height) * 0.66f
                    val left = (size.width - boxSize) / 2f
                    val top = (size.height - boxSize) * 0.44f
                    val corner = 28.dp.toPx()

                    drawRect(Color.Black.copy(alpha = 0.56f))
                    drawRoundRect(
                        color = Color.Transparent,
                        topLeft = Offset(left, top),
                        size = Size(boxSize, boxSize),
                        cornerRadius = CornerRadius(corner, corner),
                        blendMode = BlendMode.Clear,
                    )

                    // Subtle glass hairline frame
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.22f),
                        topLeft = Offset(left, top),
                        size = Size(boxSize, boxSize),
                        cornerRadius = CornerRadius(corner, corner),
                        style = Stroke(width = 1.dp.toPx()),
                    )

                    // Sweeping laser scan beam while searching
                    if (!isLocked) {
                        val lineY = top + 20.dp.toPx() + (boxSize - 40.dp.toPx()) * scanLineProgress
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    accentColor.copy(alpha = 0.9f),
                                    Color.White,
                                    accentColor.copy(alpha = 0.9f),
                                    Color.Transparent,
                                ),
                                startX = left + 16.dp.toPx(),
                                endX = left + boxSize - 16.dp.toPx(),
                            ),
                            topLeft = Offset(left + 16.dp.toPx(), lineY),
                            size = Size(boxSize - 32.dp.toPx(), 2.5.dp.toPx()),
                        )
                    }

                    // Four glowing corner arcs
                    val strokeW = 4.dp.toPx()
                    val arm = 30.dp.toPx()
                    val cColor = accentColor.copy(alpha = if (isLocked) 1f else glowPulse)
                    val s = Stroke(width = strokeW, cap = StrokeCap.Round)
                    val r = corner
                    val d = r * 2f

                    // Top-left
                    drawArc(cColor, 180f, 90f, false, Offset(left, top), Size(d, d), style = s)
                    drawLine(cColor, Offset(left + r, top), Offset(left + r + arm, top), strokeW, StrokeCap.Round)
                    drawLine(cColor, Offset(left, top + r), Offset(left, top + r + arm), strokeW, StrokeCap.Round)
                    // Top-right
                    drawArc(cColor, 270f, 90f, false, Offset(left + boxSize - d, top), Size(d, d), style = s)
                    drawLine(cColor, Offset(left + boxSize - r - arm, top), Offset(left + boxSize - r, top), strokeW, StrokeCap.Round)
                    drawLine(cColor, Offset(left + boxSize, top + r), Offset(left + boxSize, top + r + arm), strokeW, StrokeCap.Round)
                    // Bottom-left
                    drawArc(cColor, 90f, 90f, false, Offset(left, top + boxSize - d), Size(d, d), style = s)
                    drawLine(cColor, Offset(left + r, top + boxSize), Offset(left + r + arm, top + boxSize), strokeW, StrokeCap.Round)
                    drawLine(cColor, Offset(left, top + boxSize - r - arm), Offset(left, top + boxSize - r), strokeW, StrokeCap.Round)
                    // Bottom-right
                    drawArc(cColor, 0f, 90f, false, Offset(left + boxSize - d, top + boxSize - d), Size(d, d), style = s)
                    drawLine(cColor, Offset(left + boxSize - r - arm, top + boxSize), Offset(left + boxSize - r, top + boxSize), strokeW, StrokeCap.Round)
                    drawLine(cColor, Offset(left + boxSize, top + boxSize - r - arm), Offset(left + boxSize, top + boxSize - r), strokeW, StrokeCap.Round)
                }

                // Success lock-on checkmark badge centered inside viewfinder
                if (isLocked) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF34D399).copy(alpha = 0.24f))
                            .border(2.dp, Color(0xFF34D399), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "QR scanned",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                }
            }

            // Top Liquid Glass Bar (Close / Title Pill / Torch Toggle)
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiquidGlassIconButton(
                    onClick = onDismiss,
                    size = 44.dp,
                    containerColor = Color.Black.copy(alpha = 0.42f),
                    contentColor = Color.White,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close scanner",
                        modifier = Modifier.size(20.dp),
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.42f),
                    modifier = Modifier.border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.08f)),
                        ),
                        shape = CircleShape,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (isLocked) "Matched!" else "Scan QR Code",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                LiquidGlassIconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        torchEnabled = !torchEnabled
                    },
                    enabled = hasCameraPermission && cameraError == null && cameraRef?.cameraInfo?.hasFlashUnit() == true,
                    size = 44.dp,
                    containerColor = if (torchEnabled) Color.White.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.42f),
                    contentColor = if (torchEnabled) Color(0xFFFFD166) else Color.White,
                ) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = "Toggle flashlight",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Bottom Liquid Glass Bar (Gallery / Hint Pill / Paste Link or Room Code)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.Black.copy(alpha = 0.46f),
                    modifier = Modifier.border(
                        width = 0.75.dp,
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(18.dp),
                    ),
                ) {
                    Text(
                        text = "Scan Watch Party invite or shared video QR",
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LiquidGlassIconButton(
                            onClick = { galleryLauncher.launch("image/*") },
                            size = 54.dp,
                            containerColor = Color.Black.copy(alpha = 0.44f),
                            contentColor = Color.White,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = "Pick QR from gallery",
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Text("Gallery", color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LiquidGlassIconButton(
                            onClick = pasteFromClipboard,
                            size = 54.dp,
                            containerColor = Color.Black.copy(alpha = 0.44f),
                            contentColor = Color.White,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = "Paste link or room code",
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Text("Paste", color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Fallback Liquid Glass card for non-URL / unknown QR text
            val unknownText = rawTextResult
            if (unknownText != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.62f))
                        .clickable {
                            rawTextResult = null
                            scanConsumed.set(false)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = Color(0xFF141416),
                        modifier = Modifier
                            .widthIn(max = 330.dp)
                            .padding(horizontal = 24.dp)
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(26.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "Scanned Text",
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = unknownText,
                                color = Color.White.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TextButton(
                                    onClick = {
                                        rawTextResult = null
                                        scanConsumed.set(false)
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Scan Again", color = Color.White.copy(alpha = 0.85f))
                                }
                                Button(
                                    onClick = {
                                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cb.setPrimaryClip(ClipData.newPlainText("Scanned QR", unknownText))
                                        Toast.makeText(context, "Copied!", Toast.LENGTH_SHORT).show()
                                        onDismiss()
                                    },
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = Color.Black,
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun resolveShareLinkMedia(shareUrl: String): Pair<String, String?>? = runCatching {
    val sep = if (shareUrl.contains('?')) "&" else "?"
    val metaUrl = java.net.URL("${shareUrl}${sep}json=1")
    val conn = (metaUrl.openConnection() as java.net.HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 8000
        readTimeout = 8000
        setRequestProperty("Accept", "application/json")
    }
    try {
        if (conn.responseCode !in 200..299) return@runCatching null
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = org.json.JSONObject(body)
        val tdlibUri = json.optString("tdlib_uri").trim()
        val streamUrl = json.optString("stream_url").trim()
        val title = json.optString("title").trim().takeIf { it.isNotEmpty() }
        val preferredUrl = if (json.optBoolean("direct_mtproto", false) && tdlibUri.isNotEmpty()) {
            tdlibUri
        } else {
            streamUrl.ifEmpty { tdlibUri }
        }
        if (preferredUrl.isEmpty()) null else preferredUrl to title
    } finally {
        conn.disconnect()
    }
}.getOrNull()

private fun decodeQrFromImageProxy(
    imageProxy: ImageProxy,
    reader: QRCodeReader,
    hints: Map<DecodeHintType, Any>,
): String? {
    val plane = imageProxy.planes.firstOrNull() ?: return null
    val width = imageProxy.width
    val height = imageProxy.height
    if (width <= 0 || height <= 0) return null

    val buffer = plane.buffer
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val yData = ByteArray(width * height)
    if (pixelStride == 1 && rowStride == width) {
        buffer.rewind()
        buffer.get(yData, 0, min(buffer.remaining(), yData.size))
    } else {
        for (y in 0 until height) {
            val rowStart = y * rowStride
            for (x in 0 until width) {
                val idx = rowStart + x * pixelStride
                if (idx < buffer.limit()) {
                    yData[y * width + x] = buffer.get(idx)
                }
            }
        }
    }

    // Try natural orientation first
    tryDecodeYuv(yData, width, height, reader, hints)?.let { return it }

    // Rotate 90° clockwise for portrait camera sensors
    val rotated = ByteArray(width * height)
    for (y in 0 until height) {
        for (x in 0 until width) {
            rotated[x * height + (height - y - 1)] = yData[y * width + x]
        }
    }
    return tryDecodeYuv(rotated, height, width, reader, hints)
}

private fun tryDecodeYuv(
    yuv: ByteArray,
    width: Int,
    height: Int,
    reader: QRCodeReader,
    hints: Map<DecodeHintType, Any>,
): String? {
    return try {
        val source = PlanarYUVLuminanceSource(yuv, width, height, 0, 0, width, height, false)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        reader.decode(bitmap, hints).text
    } catch (_: Throwable) {
        null
    } finally {
        reader.reset()
    }
}

private fun decodeQrFromGalleryUri(context: Context, uri: Uri): String? {
    return runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        val maxDim = maxOf(opts.outWidth, opts.outHeight)
        var sample = 1
        while (maxDim / sample > 1280) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return@runCatching null
        try {
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            val reader = QRCodeReader()
            val hints = mapOf(
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            )
            reader.decode(binaryBitmap, hints).text
        } finally {
            bitmap.recycle()
        }
    }.getOrNull()
}
