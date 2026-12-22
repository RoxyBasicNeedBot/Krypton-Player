/*
 * Container-transform card-expand / back-shrink animation ported from Mochy Music (GPL-3.0):
 * https://github.com/realidkroo/Mochy-Music
 * (ui/component/ContainerTransform.kt, ui/component/SharedElementTransition.kt,
 *  ui/screens/settings/SettingsGridView.kt & ui/screens/NavigationBuilder.kt)
 */
package dev.roxy.kryptonplayer.core.ui.components

import android.os.Build
import android.view.RoundedCorner
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry

/** Shared transition scope provided at the NavHost root (`MainActivity`). */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** AnimatedVisibilityScope of the current NavBackStackEntry (provided by navigation wrappers). */
val LocalNavAnimatedContentScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Exact Mochy Music container-transform & receding-page physics tokens. */
object MochyContainerMotion {
    /** Soft iOS-like interruptible spring a page expands out of its tapped card on (~0.6s). */
    const val ContainerOpenDamping = 0.88f
    const val ContainerOpenStiffness = 150f

    /** Fixed-length decelerating curve with zero landing slope so back-shrink lands smoothly into its card. */
    const val ContainerCloseMillis = 600
    val ContainerCloseEasing = CubicBezierEasing(0.26f, 0.04f, 0.0f, 1.0f)

    internal val CardOpenSpec = spring(
        dampingRatio = ContainerOpenDamping,
        stiffness = ContainerOpenStiffness,
        visibilityThreshold = Rect.VisibilityThreshold,
    )
    internal val CardCloseSpec = tween<Rect>(ContainerCloseMillis, easing = ContainerCloseEasing)

    /** Receding page scale spring & returning page scale ease synced to the card transform clock. */
    val HomeRecedeSpring = spring(
        dampingRatio = ContainerOpenDamping,
        stiffness = ContainerOpenStiffness,
        visibilityThreshold = 0.001f,
    )
    val HomeReturnEase = tween<Float>(ContainerCloseMillis, easing = ContainerCloseEasing)

    private val FallbackCloseEasing = CubicBezierEasing(0.22f, 0f, 0f, 1f)

    fun coverFallbackEnter(): EnterTransition =
        scaleIn(HomeRecedeSpring, initialScale = 0.72f, transformOrigin = TransformOrigin(0.5f, 0.22f))

    fun coverFallbackPopExit(): ExitTransition =
        scaleOut(
            animationSpec = tween(340, easing = FallbackCloseEasing),
            targetScale = 0f,
            transformOrigin = TransformOrigin(0.5f, 0.22f),
        )
}

@OptIn(ExperimentalSharedTransitionApi::class)
private val ContainerBoundsTransform = BoundsTransform { initial, target ->
    if (target.width < initial.width || target.height < initial.height) {
        MochyContainerMotion.CardCloseSpec
    } else {
        MochyContainerMotion.CardOpenSpec
    }
}

private const val NO_HOST_SENTINEL = "\u0000"
private fun screenKey(key: String, screenId: String?) = "$key@$screenId"
private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float = start + (stop - start) * fraction

/** Tracks live bounds, radii, host screens, and active targets for card↔page morph transitions (main thread only). */
private object ContainerTransformRegistry {
    val sourceWidths = HashMap<String, Float>()
    val sourceHeights = HashMap<String, Float>()
    val sourceRadii = HashMap<String, Dp>()
    val hosts = HashMap<String, MutableList<String>>()
    val scopedOwners = HashMap<String, MutableList<TransformOwner>>()
    val activeTargets = HashMap<String, Int>()
    val preferredOwnerIndex = HashMap<String, Int>()
    val pendingTargetHosts = HashMap<String, String>()
    var targetWidth = 0f
    var targetHeight = 0f

    fun registerTarget(scoped: String) {
        activeTargets[scoped] = (activeTargets[scoped] ?: 0) + 1
    }

    fun forgetIfUnused(key: String, scoped: String) {
        if (scoped in scopedOwners || scoped in activeTargets) return
        sourceWidths.remove(scoped)
        sourceHeights.remove(scoped)
        sourceRadii.remove(scoped)
        preferredOwnerIndex.remove(scoped)
    }

    fun unregisterTarget(key: String, scoped: String) {
        val next = (activeTargets[scoped] ?: 0) - 1
        if (next <= 0) {
            activeTargets.remove(scoped)
            preferredOwnerIndex.remove(scoped)
            forgetIfUnused(key, scoped)
        } else {
            activeTargets[scoped] = next
        }
    }
}

/**
 * Tracks which Settings sub-page back-stack entries were opened by tapping an All Settings Grid card,
 * so the container-expand and back-shrink morph only runs for Grid mode (never List/Search/Tips).
 */
object SettingsGridTransition {
    private var pendingKey: String? = null
    private val openedEntries = HashMap<String, String>()

    fun cardTransformKey(route: String): String = "settings-card-${route.substringBefore('?')}"

    fun arm(route: String) {
        val key = cardTransformKey(route)
        pendingKey = key
        armContainerTransformKey(key)
    }

    fun clearPending() {
        pendingKey = null
    }

    fun claimForEntry(entry: NavBackStackEntry, route: String?): Boolean {
        if (route == null) return false
        val key = cardTransformKey(route)
        if (openedEntries[entry.id] == key) return true
        if (pendingKey == key) {
            pendingKey = null
            openedEntries[entry.id] = key
            val observer = object : LifecycleEventObserver {
                override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                    if (event == Lifecycle.Event.ON_DESTROY) {
                        openedEntries.remove(entry.id)
                        source.lifecycle.removeObserver(this)
                    }
                }
            }
            entry.lifecycle.addObserver(observer)
            return true
        }
        return false
    }

    fun keyForEntry(entryId: String): String? = openedEntries[entryId]
}

/** Tracks the receding dim state behind each Settings card morph. */
object MochyRecedeDimRegistry {
    private val states = HashMap<String, MutableState<Boolean>>()

    fun stateFor(entryId: String): MutableState<Boolean> =
        states.getOrPut(entryId) { mutableStateOf(false) }

    fun mark(entryId: String) {
        stateFor(entryId).value = true
    }

    fun clear(entryId: String) {
        states[entryId]?.value = false
    }

    fun release(entryId: String, state: MutableState<Boolean>) {
        if (states[entryId] === state) states.remove(entryId)
    }
}

/** Dims the departing Settings page smoothly on the exact same clock as its `scaleOut(0.92f)`. */
@Composable
fun MochyRecedeDimBox(
    entryId: String,
    scope: AnimatedContentScope,
    dimColor: Color = Color.Black,
    content: @Composable () -> Unit,
) {
    val activeState = remember(entryId) { MochyRecedeDimRegistry.stateFor(entryId) }
    DisposableEffect(entryId, activeState) {
        onDispose { MochyRecedeDimRegistry.release(entryId, activeState) }
    }
    val progress = if (activeState.value) {
        scope.transition.animateFloat(
            transitionSpec = {
                if (targetState == EnterExitState.PostExit) {
                    MochyContainerMotion.HomeRecedeSpring
                } else {
                    MochyContainerMotion.HomeReturnEase
                }
            },
            label = "mochy_recede_dim",
        ) { state -> if (state == EnterExitState.Visible) 0f else 1f }
    } else {
        null
    }
    Box(modifier = Modifier.fillMaxSize()) {
        content()
        if (progress != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val a = progress.value.coerceIn(0f, 1f) * 0.55f
                        if (a > 0.001f) drawRect(dimColor.copy(alpha = a))
                    },
            )
        }
    }
}

fun armContainerTransformKey(key: String?) {
    if (key == null) return
    ContainerTransformRegistry.scopedOwners.forEach { (scoped, list) ->
        if (scoped.startsWith("$key@") && list.isNotEmpty() && list.none { it.isPrimary }) {
            list.first().isPrimary = true
        }
    }
}

fun prepareContainerTransformEnter(
    key: String?,
    fromEntryId: String?,
    toEntryId: String?,
): Boolean {
    if (key == null || fromEntryId == null || toEntryId == null) return false
    val hasHost = ContainerTransformRegistry.hosts[key]?.contains(fromEntryId) == true
    if (ContainerTransformRegistry.pendingTargetHosts.size > 16) {
        ContainerTransformRegistry.pendingTargetHosts.clear()
    }
    ContainerTransformRegistry.pendingTargetHosts[toEntryId] = if (hasHost) fromEntryId else NO_HOST_SENTINEL
    return hasHost
}

fun hasContainerTransformTarget(key: String?, hostEntryId: String?): Boolean =
    key != null && hostEntryId != null && (ContainerTransformRegistry.activeTargets[screenKey(key, hostEntryId)] ?: 0) > 0

@Composable
private fun currentScreenId(): String = (LocalViewModelStoreOwner.current as? NavBackStackEntry)?.id.orEmpty()

@OptIn(ExperimentalSharedTransitionApi::class)
private class MorphingCornerClip(
    private val key: String,
    private val startRadius: Dp,
    private val endRadiusPx: () -> Float,
    private val onBounds: ((Rect, Float) -> Unit)? = null,
) : SharedTransitionScope.OverlayClip {
    private var clipPath: Path? = null

    override fun getClipPath(
        sharedContentState: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path {
        val fromW = ContainerTransformRegistry.sourceWidths[key]
        val toW = ContainerTransformRegistry.targetWidth
        val fromH = ContainerTransformRegistry.sourceHeights[key]
        val toH = ContainerTransformRegistry.targetHeight
        val dw = if (fromW != null) toW - fromW else 0f
        val dh = if (fromH != null) toH - fromH else 0f
        val t = when {
            dh > dw && dh > 1f && fromH != null -> ((bounds.height - fromH) / dh).coerceIn(0f, 1f)
            dw > 1f && fromW != null -> ((bounds.width - fromW) / dw).coerceIn(0f, 1f)
            else -> 1f
        }
        onBounds?.invoke(bounds, t)
        val start = ContainerTransformRegistry.sourceRadii[key] ?: startRadius
        val radius = lerpFloat(with(density) { start.toPx() }, endRadiusPx(), t)
        val path = clipPath ?: Path().also { clipPath = it }
        path.rewind()
        path.addRoundRect(RoundRect(bounds, CornerRadius(radius)))
        return path
    }
}

@Composable
private fun rememberMorphingCornerClip(
    key: String,
    startRadius: Dp,
    onBounds: ((Rect, Float) -> Unit)? = null,
): MorphingCornerClip {
    val view = LocalView.current
    val endRadius = remember(view) { screenCornerRadiusPx(view) }
    return remember(key, startRadius, endRadius, onBounds) {
        MorphingCornerClip(key, startRadius, { endRadius }, onBounds)
    }
}

private fun screenCornerRadiusPx(view: View): Float =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) roundedCornerRadiusPx(view) else 0f

@RequiresApi(Build.VERSION_CODES.S)
private fun roundedCornerRadiusPx(view: View): Float =
    view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f

private class TransformOwner(
    val key: String,
    val screenId: String,
    val scoped: String,
) : RememberObserver {
    private val owners = ContainerTransformRegistry.scopedOwners.getOrPut(scoped) { mutableListOf() }.also { it += this }
    private val hostList = ContainerTransformRegistry.hosts.getOrPut(key) { mutableListOf() }.also { it += screenId }
    var coordinates: LayoutCoordinates? = null
    private var lastSize = IntSize.Zero
    private var lastRadius = Dp.Unspecified

    fun place(at: LayoutCoordinates, radius: Dp) {
        coordinates = at
        if (at.size == lastSize && radius == lastRadius) return
        lastSize = at.size
        lastRadius = radius
        if (isPrimary) publish()
    }

    private fun publish() {
        if (lastSize == IntSize.Zero) return
        ContainerTransformRegistry.sourceWidths[scoped] = lastSize.width.toFloat()
        ContainerTransformRegistry.sourceHeights[scoped] = lastSize.height.toFloat()
        ContainerTransformRegistry.sourceRadii[scoped] = lastRadius
    }

    var isPrimary by mutableStateOf(owners.size == 1)

    init {
        if ((ContainerTransformRegistry.activeTargets[scoped] ?: 0) > 0) {
            val preferred = ContainerTransformRegistry.preferredOwnerIndex[scoped]
            if (preferred != null && preferred == owners.lastIndex && !isPrimary) {
                owners.forEach { it.isPrimary = (it === this) }
            }
        }
    }

    fun claim() {
        val index = owners.indexOf(this)
        if (index >= 0) ContainerTransformRegistry.preferredOwnerIndex[scoped] = index
        if (owners.size > 1 && !isPrimary) {
            owners.forEach { it.isPrimary = (it === this) }
            publish()
        }
    }

    override fun onRemembered() = Unit
    override fun onForgotten() = release()
    override fun onAbandoned() = release()

    private fun release() {
        val wasPrimary = isPrimary
        owners.remove(this)
        if (owners.isEmpty()) {
            ContainerTransformRegistry.scopedOwners.remove(scoped)
        } else if (wasPrimary) {
            owners.first().apply {
                isPrimary = true
                publish()
            }
        }
        hostList.remove(screenId)
        if (hostList.isEmpty()) ContainerTransformRegistry.hosts.remove(key)
        ContainerTransformRegistry.forgetIfUnused(key, scoped)
    }
}

private class TargetRegistration(private val key: String, private val scoped: String) : RememberObserver {
    init {
        ContainerTransformRegistry.registerTarget(scoped)
    }

    override fun onRemembered() = Unit
    override fun onForgotten() = ContainerTransformRegistry.unregisterTarget(key, scoped)
    override fun onAbandoned() = ContainerTransformRegistry.unregisterTarget(key, scoped)
}

/**
 * Source side of Mochy Music's card-expand / back-shrink animation.
 * Apply BEFORE `.clip(...)` so the shared overlay morphs rounded corners smoothly from card to screen.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.containerTransformSource(
    key: String?,
    cornerRadius: Dp = 20.dp,
): Modifier {
    if (key == null) return this
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val visibilityScope = LocalNavAnimatedContentScope.current ?: return this
    val screenId = currentScreenId()
    val scoped = remember(key, screenId) { screenKey(key, screenId) }
    val owner = remember(scoped) { TransformOwner(key, screenId, scoped) }

    val placed = this
        .onPlaced { owner.place(it, cornerRadius) }
        .onFocusChanged { if (it.hasFocus) owner.claim() }

    if (!owner.isPrimary) return placed

    val cardOpacity = remember(scoped) { mutableFloatStateOf(0f) }
    val onBounds = remember(scoped, visibilityScope) {
        { _: Rect, remaining: Float ->
            if (visibilityScope.transition.targetState == EnterExitState.Visible) {
                val t = ((0.17f - remaining) / 0.13f).coerceIn(0f, 1f)
                cardOpacity.floatValue = t * t * (3f - 2f * t)
            }
        }
    }
    val clip = rememberMorphingCornerClip(scoped, cornerRadius, onBounds)
    return with(sharedScope) {
        val state = rememberSharedContentState(scoped)
        placed
            .sharedBounds(
                sharedContentState = state,
                animatedVisibilityScope = visibilityScope,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                boundsTransform = ContainerBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillBounds),
                zIndexInOverlay = 2f,
                clipInOverlayDuringTransition = clip,
            )
            .drawWithCache {
                var paint: Paint? = null
                val bounds = Rect(Offset.Zero, size)
                onDrawWithContent {
                    if (!state.isMatchFound || !sharedScope.isTransitionActive) {
                        drawContent()
                    } else if (visibilityScope.transition.targetState == EnterExitState.Visible) {
                        val opacity = cardOpacity.floatValue
                        if (opacity >= 1f) {
                            drawContent()
                        } else if (opacity > 0f) {
                            val blend = paint ?: Paint().also { paint = it }
                            blend.alpha = opacity
                            drawContext.canvas.withSaveLayer(bounds, blend) { drawContent() }
                        }
                    }
                }
            }
    }
}

/**
 * Target side of Mochy Music's card-expand / back-shrink animation.
 * Expands out of the matching source card on open and glides back into it on back/predictive-back.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.containerTransformTarget(
    key: String?,
    sourceCornerRadius: Dp = 20.dp,
    requireSource: Boolean = false,
): Modifier {
    if (key == null) return this
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val visibilityScope = LocalNavAnimatedContentScope.current ?: return this
    val own = currentScreenId()
    val savedHost = rememberSaveable(key) {
        ContainerTransformRegistry.pendingTargetHosts.remove(own)
            ?: ContainerTransformRegistry.hosts[key]?.lastOrNull { it != own }
            ?: NO_HOST_SENTINEL
    }
    val hostId = savedHost.takeUnless { it == NO_HOST_SENTINEL }
    if (requireSource && hostId == null) return this
    val scoped = remember(key, hostId) { screenKey(key, hostId) }
    remember(scoped) { TargetRegistration(key, scoped) }
    val clip = rememberMorphingCornerClip(scoped, sourceCornerRadius)

    return with(sharedScope) {
        val sharedContentState = rememberSharedContentState(scoped)
        this@containerTransformTarget
            .sharedBounds(
                sharedContentState = sharedContentState,
                animatedVisibilityScope = visibilityScope,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                boundsTransform = ContainerBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.Crop, Alignment.TopCenter),
                zIndexInOverlay = 1f,
                clipInOverlayDuringTransition = clip,
            )
            .onSizeChanged {
                ContainerTransformRegistry.targetWidth = it.width.toFloat()
                ContainerTransformRegistry.targetHeight = it.height.toFloat()
            }
    }
}

/**
 * In-screen card-expand source for transitions inside an `AnimatedContent` (e.g., Krypton Hub
 * "App Settings" card -> All Settings directory), reusing the exact Mochy spring & close curve.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.localContainerTransformSource(
    key: String,
    visibilityScope: AnimatedVisibilityScope,
    cornerRadius: Dp = 22.dp,
): Modifier {
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val owner = remember(key) { TransformOwner(key, "local", key) }
    val placed = this.onPlaced { owner.place(it, cornerRadius) }
    val cardOpacity = remember(key) { mutableFloatStateOf(0f) }
    val onBounds = remember(key, visibilityScope) {
        { _: Rect, remaining: Float ->
            if (visibilityScope.transition.targetState == EnterExitState.Visible) {
                val t = ((0.17f - remaining) / 0.13f).coerceIn(0f, 1f)
                cardOpacity.floatValue = t * t * (3f - 2f * t)
            }
        }
    }
    val clip = rememberMorphingCornerClip(key, cornerRadius, onBounds)
    return with(sharedScope) {
        val state = rememberSharedContentState(key)
        placed
            .sharedBounds(
                sharedContentState = state,
                animatedVisibilityScope = visibilityScope,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                boundsTransform = ContainerBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillBounds),
                zIndexInOverlay = 2f,
                clipInOverlayDuringTransition = clip,
            )
            .drawWithCache {
                var paint: Paint? = null
                val bounds = Rect(Offset.Zero, size)
                onDrawWithContent {
                    if (!state.isMatchFound || !sharedScope.isTransitionActive) {
                        drawContent()
                    } else if (visibilityScope.transition.targetState == EnterExitState.Visible) {
                        val opacity = cardOpacity.floatValue
                        if (opacity >= 1f) {
                            drawContent()
                        } else if (opacity > 0f) {
                            val blend = paint ?: Paint().also { paint = it }
                            blend.alpha = opacity
                            drawContext.canvas.withSaveLayer(bounds, blend) { drawContent() }
                        }
                    }
                }
            }
    }
}

/**
 * In-screen card-expand target paired with [localContainerTransformSource].
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.localContainerTransformTarget(
    key: String,
    visibilityScope: AnimatedVisibilityScope,
    sourceCornerRadius: Dp = 22.dp,
): Modifier {
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    remember(key) { TargetRegistration(key, key) }
    val clip = rememberMorphingCornerClip(key, sourceCornerRadius)
    return with(sharedScope) {
        val state = rememberSharedContentState(key)
        this@localContainerTransformTarget
            .sharedBounds(
                sharedContentState = state,
                animatedVisibilityScope = visibilityScope,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                boundsTransform = ContainerBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.Crop, Alignment.TopCenter),
                zIndexInOverlay = 1f,
                clipInOverlayDuringTransition = clip,
            )
            .onSizeChanged {
                ContainerTransformRegistry.targetWidth = it.width.toFloat()
                ContainerTransformRegistry.targetHeight = it.height.toFloat()
            }
    }
}
