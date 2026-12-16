package dev.roxy.kryptonplayer.onboarding

import android.content.Context
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoubleArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import kotlinx.coroutines.launch

/**
 * Pure Black & White monochrome design tokens blending obsidian layered surfaces
 * with full-pill capsule ergonomics and crisp contrast.
 */
internal object KryptonOnbColors {
    val OuterBlack = Color(0xFF000000)
    val Page = Color(0xFF121212)
    val GradientWash = Color(0xFF2B2B32)
    val Dot = Color(0xFF27272C)
    val WordOutline = Color(0xFF34343B)
    val Handle = Color(0xFF4B4B54)
    val Card = Color(0xFF1C1C1F)
    val CardElevated = Color(0xFF26262B)
    val CardPressed = Color(0xFF303036)
    val CardBorder = Color(0xFF2E2E35)
    val BorderActive = Color(0xFFFFFFFF)
    val Title = Color(0xFFFFFFFF)
    val WelcomeLead = Color(0xFF9C9CA4)
    val Subtitle = Color(0xFFB5B5BE)
    val ClosingLine = Color(0xFFE4E4EA)
    val Muted = Color(0xFF8E8E96)
    val Faint = Color(0xFF62626A)
    val ButtonPrimaryBg = Color(0xFFFFFFFF)
    val ButtonPrimaryPressed = Color(0xFFE4E4EA)
    val ButtonPrimaryText = Color(0xFF0E0E10)
    val ButtonSecondaryBg = Color(0xFF242429)
    val ButtonSecondaryPressed = Color(0xFF2E2E34)
    val ButtonSecondaryText = Color(0xFFF3F3F6)
    val BadgeBg = Color(0xFF242429)
    val BadgeContent = Color(0xFFFFFFFF)
    val SilverAccent = Color(0xFFD6D6DC)

    val MaxContentWidth = 560.dp
    val TopClearance = 44.dp
}

internal val KryptonTitleTracking = (-0.04).em
internal val KryptonSubtitleTracking = (-0.03).em

internal data class OnboardingCardIdentity(
    val username: String,
    val profilePicUri: String?,
    val cardNumber: String,
    val joinedText: String,
)

/**
 * Shared persistence helper for `krypton_profile_prefs` so Onboarding Profile, Pass Finale,
 * Home Top Bar, and Krypton Hub stay completely synchronized.
 */
internal object OnboardingProfilePrefs {
    private const val PREFS_NAME = "krypton_profile_prefs"
    private const val KEY_USERNAME = "username"
    private const val KEY_PHOTO = "profile_pic_uri"
    private const val KEY_CARD_NUMBER = "card_number"
    private const val KEY_JOINED_TEXT = "joined_text"
    private const val AVATAR_PREFIX = "user_profile_avatar_"
    private const val LEGACY_AVATAR_PREFIX = "profile_pic_"

    fun getRawUsername(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_USERNAME, "") ?: ""
    }

    fun updateUsername(context: Context, rawInput: String) {
        val trimmed = rawInput.trim()
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (trimmed.isEmpty()) {
            editor.remove(KEY_USERNAME)
        } else {
            editor.putString(KEY_USERNAME, trimmed.take(32))
        }
        editor.apply()
    }

    fun getProfilePicUri(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_PHOTO, null)?.takeIf { it.isNotBlank() }
    }

    fun saveAvatarFromUri(context: Context, uri: Uri): String {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedPath = runCatching {
            val destFile = File(app.filesDir, "$AVATAR_PREFIX${System.currentTimeMillis()}.jpg")
            app.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            app.filesDir.listFiles()?.forEach { file ->
                val isAvatar = file.name.startsWith(AVATAR_PREFIX) || file.name.startsWith(LEGACY_AVATAR_PREFIX)
                if (isAvatar && file.absolutePath != destFile.absolutePath) {
                    runCatching { file.delete() }
                }
            }
            destFile.absolutePath
        }.getOrNull() ?: uri.toString()

        prefs.edit().putString(KEY_PHOTO, savedPath).apply()
        return savedPath
    }

    fun ensureCardIdentity(context: Context): OnboardingCardIdentity {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingNumber = prefs.getString(KEY_CARD_NUMBER, null)?.takeIf { it.isNotBlank() }
        val cardNumber = existingNumber ?: (10_000_000_000L + Random.nextLong(89_999_999_999L)).toString()

        val existingJoined = prefs.getString(KEY_JOINED_TEXT, null)?.takeIf { it.isNotBlank() }
        val joinedText = existingJoined ?: ("joined in " + SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date()))

        if (existingNumber == null || existingJoined == null) {
            prefs.edit()
                .putString(KEY_CARD_NUMBER, cardNumber)
                .putString(KEY_JOINED_TEXT, joinedText)
                .apply()
        }

        val displayName = prefs.getString(KEY_USERNAME, null)?.takeIf { it.isNotBlank() } ?: "Cinema Member"
        val photoUri = prefs.getString(KEY_PHOTO, null)?.takeIf { it.isNotBlank() }

        return OnboardingCardIdentity(
            username = displayName,
            profilePicUri = photoUri,
            cardNumber = cardNumber,
            joinedText = joinedText,
        )
    }
}

internal fun Modifier.onbStaggeredReveal(
    progress: Float,
    startAt: Float,
    span: Float = 0.45f,
    slideDistanceDp: Float = 18f,
): Modifier = graphicsLayer {
    val local = ((progress - startAt) / span).coerceIn(0f, 1f)
    val eased = MochyMotion.EaseOut.transform(local)
    alpha = eased
    translationY = (1f - eased) * slideDistanceDp.dp.toPx()
}

@Composable
internal fun rememberOnbSidePadding(maxWidth: Dp): Dp = remember(maxWidth) {
    if (maxWidth < 340.dp) 20.dp else 28.dp
}

/**
 * Recessed modal sheet shell:
 * Scales the underlying app subtly (0.92x, 32.dp corners) while the rounded charcoal onboarding sheet
 * sits over pure black, then smoothly expands the app back to 1.0x when onboarding finishes.
 */
@Composable
fun KryptonOnboardingSheetShell(
    showOnboarding: Boolean,
    onboardingContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    mainContent: @Composable () -> Unit,
) {
    val overlayProgress = remember { Animatable(if (showOnboarding) 0.08f else 0f) }

    LaunchedEffect(showOnboarding) {
        overlayProgress.animateTo(
            targetValue = if (showOnboarding) 1f else 0f,
            animationSpec = tween(
                durationMillis = if (showOnboarding) 520 else 380,
                easing = MochyMotion.EaseOut,
            ),
        )
    }

    val progress = overlayProgress.value
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(KryptonOnbColors.OuterBlack),
    ) {
        val screenHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        // Underlying main application content recessed gently when onboarding is active
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scale = 1f - 0.08f * progress
                    scaleX = scale
                    scaleY = scale
                    translationY = (statusTop.toPx() * 0.45f) * progress
                    clip = progress > 0.001f
                    shape = RoundedCornerShape((32f * progress).dp)
                    alpha = 1f - 0.35f * progress
                },
        ) {
            mainContent()
        }

        // Elevated rounded-top matte charcoal onboarding sheet
        if (progress > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = statusTop + 10.dp)
                    .graphicsLayer {
                        translationY = screenHeightPx * (1f - progress)
                        clip = true
                        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
                    }
                    .background(KryptonOnbColors.Page),
            ) {
                onboardingContent()

                // Signature centered matte drag-handle pill at top of sheet
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .width(56.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(KryptonOnbColors.Handle.copy(alpha = 0.72f)),
                )
            }
        }
    }
}

/**
 * Shared onboarding page layout with top badge, tight-tracked display title,
 * scrollable content area, and pinned navigation-bar-safe footer.
 */
@Composable
internal fun KryptonOnboardingPage(
    badge: @Composable () -> Unit,
    title: String,
    subtitle: String? = null,
    stepIndex: Int? = null,
    totalSteps: Int = 3,
    onSkip: (() -> Unit)? = null,
    skipLabel: String = "Skip",
    toastMessage: String? = null,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    footer: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val enterAnim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enterAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
        )
    }
    val reveal = enterAnim.value

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(KryptonOnbColors.Page),
    ) {
        val side = rememberOnbSidePadding(maxWidth)
        KryptonWelcomeDots(spacing = 22.dp)

        // Subtle monochrome top radial header wash
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            KryptonOnbColors.GradientWash.copy(alpha = 0.62f),
                            KryptonOnbColors.Page.copy(alpha = 0f),
                        ),
                        center = Offset(240f, 80f),
                        radius = 680f,
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = KryptonOnbColors.MaxContentWidth)
                .fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal = side)
                    .padding(top = KryptonOnbColors.TopClearance + 14.dp, bottom = 16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onbStaggeredReveal(progress = reveal, startAt = 0.00f, slideDistanceDp = 12f),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    badge()
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (stepIndex != null) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                repeat(totalSteps) { index ->
                                    val isCurrent = index == stepIndex
                                    val isDone = index < stepIndex
                                    val dotWidth by animateDpAsState(
                                        targetValue = if (isCurrent) 24.dp else 7.dp,
                                        animationSpec = spring(
                                            dampingRatio = 0.78f,
                                            stiffness = 520f,
                                        ),
                                        label = "onbStepDotWidth",
                                    )
                                    val dotColor by animateColorAsState(
                                        targetValue = when {
                                            isCurrent -> KryptonOnbColors.Title
                                            isDone -> KryptonOnbColors.SilverAccent.copy(alpha = 0.75f)
                                            else -> KryptonOnbColors.CardBorder
                                        },
                                        animationSpec = tween(durationMillis = 260, easing = MochyMotion.EaseOut),
                                        label = "onbStepDotColor",
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(dotWidth)
                                            .height(6.dp)
                                            .clip(CircleShape)
                                            .background(dotColor),
                                    )
                                }
                            }
                        }

                        if (onSkip != null) {
                            val skipInteraction = remember { MutableInteractionSource() }
                            val isSkipPressed by skipInteraction.collectIsPressedAsState()
                            val skipScale by animateFloatAsState(
                                targetValue = if (isSkipPressed) 0.94f else 1f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                                label = "onbSkipScale",
                            )
                            Surface(
                                modifier = Modifier
                                    .scale(skipScale)
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = skipInteraction,
                                        indication = null,
                                        onClick = onSkip,
                                    ),
                                shape = CircleShape,
                                color = KryptonOnbColors.CardElevated,
                                border = BorderStroke(1.dp, KryptonOnbColors.CardBorder),
                            ) {
                                Text(
                                    text = skipLabel,
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = KryptonOnbColors.SilverAccent,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                Text(
                    text = title,
                    fontFamily = JioHotstarFontFamily,
                    color = KryptonOnbColors.Title,
                    fontSize = 34.sp,
                    lineHeight = 38.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = KryptonTitleTracking,
                    modifier = Modifier.onbStaggeredReveal(progress = reveal, startAt = 0.08f, slideDistanceDp = 16f),
                )

                if (subtitle != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = subtitle,
                        fontFamily = JioHotstarFontFamily,
                        color = KryptonOnbColors.Subtitle,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = KryptonSubtitleTracking,
                        modifier = Modifier.onbStaggeredReveal(progress = reveal, startAt = 0.14f, slideDistanceDp = 16f),
                    )
                }

                Spacer(Modifier.height(24.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onbStaggeredReveal(progress = reveal, startAt = 0.22f, slideDistanceDp = 22f),
                    content = content,
                )
            }

            // Floating monochrome capsule toast above footer
            AnimatedVisibility(
                visible = !toastMessage.isNullOrBlank(),
                enter = fadeIn(tween(180)) + slideInVertically(tween(220, easing = MochyMotion.EaseOut)) { it / 2 },
                exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 2 },
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 6.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = KryptonOnbColors.CardElevated,
                    border = BorderStroke(1.dp, KryptonOnbColors.BorderActive.copy(alpha = 0.24f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(KryptonOnbColors.Title),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = NextIcons.Check,
                                contentDescription = null,
                                tint = KryptonOnbColors.ButtonPrimaryText,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                        Text(
                            text = toastMessage.orEmpty(),
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = KryptonOnbColors.Title,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = side)
                    .padding(top = 8.dp, bottom = 20.dp)
                    .onbStaggeredReveal(progress = reveal, startAt = 0.28f, slideDistanceDp = 16f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = footer,
            )
        }
    }
}

@Composable
internal fun KryptonOnbBadge(
    icon: ImageVector,
    contentDescription: String? = null,
) {
    val pop = remember { Animatable(0.76f) }
    LaunchedEffect(Unit) {
        pop.animateTo(
            targetValue = 1f,
            animationSpec = MochyMotion.SpringSnappy,
        )
    }

    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }
            .clip(CircleShape)
            .background(KryptonOnbColors.BadgeBg)
            .border(1.dp, KryptonOnbColors.CardBorder, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = KryptonOnbColors.BadgeContent,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
internal fun KryptonOnbPrimaryButton(
    text: String,
    onClick: () -> Unit,
    testTag: String = "",
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showTrailingArrow: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.965f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "onbPrimaryScale",
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            !enabled -> KryptonOnbColors.ButtonSecondaryBg
            isPressed -> KryptonOnbColors.ButtonPrimaryPressed
            else -> KryptonOnbColors.ButtonPrimaryBg
        },
        animationSpec = tween(durationMillis = 120),
        label = "onbPrimaryColor",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .minimumInteractiveComponentSize()
            .scale(scale)
            .testTag(testTag),
        shape = CircleShape,
        color = bgColor,
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val fgColor = if (enabled) KryptonOnbColors.ButtonPrimaryText else KryptonOnbColors.Muted
            Text(
                text = text,
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.02).em,
                color = fgColor,
            )
            if (showTrailingArrow && enabled) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = NextIcons.ArrowForward,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun KryptonOnbSecondaryButton(
    text: String,
    onClick: () -> Unit,
    testTag: String = "",
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.965f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "onbSecondaryScale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (isPressed) KryptonOnbColors.ButtonSecondaryPressed else KryptonOnbColors.ButtonSecondaryBg,
        animationSpec = tween(durationMillis = 120),
        label = "onbSecondaryColor",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .minimumInteractiveComponentSize()
            .scale(scale)
            .testTag(testTag),
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(1.dp, KryptonOnbColors.CardBorder),
        onClick = onClick,
        interactionSource = interactionSource,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.02).em,
                color = KryptonOnbColors.ButtonSecondaryText,
            )
        }
    }
}

/**
 * Full-pill horizontal swipe-to-enter slider with double-chevron puck and accessible tap fallback.
 */
@Composable
internal fun KryptonOnbSwipeSliderButton(
    text: String,
    onSlideComplete: () -> Unit,
    testTag: String = "",
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val trackHeight = 62.dp
    val thumbSize = 50.dp
    val edgePaddingPx = with(density) { 6.dp.toPx() }
    val thumbSizePx = with(density) { thumbSize.toPx() }

    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    val maxDragPx = (trackWidthPx - thumbSizePx - edgePaddingPx * 2f).coerceAtLeast(1f)
    val dragOffsetPx = remember { Animatable(0f) }
    var triggered by remember { mutableStateOf(false) }

    val pulseTransition = rememberInfiniteTransition(label = "sliderChevronPulse")
    val chevronOffsetDp by pulseTransition.animateFloat(
        initialValue = -1.5f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "chevronOffsetDp",
    )

    val progress = (dragOffsetPx.value / maxDragPx).coerceIn(0f, 1f)

    fun triggerComplete() {
        if (triggered) return
        triggered = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            dragOffsetPx.animateTo(
                targetValue = maxDragPx,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium),
            )
            onSlideComplete()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(trackHeight)
            .clip(CircleShape)
            .background(KryptonOnbColors.CardElevated)
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        KryptonOnbColors.BorderActive.copy(alpha = 0.28f),
                        KryptonOnbColors.CardBorder,
                    ),
                ),
                shape = CircleShape,
            )
            .onSizeChanged { trackWidthPx = it.width.toFloat() }
            .clickable { triggerComplete() }
            .pointerInput(maxDragPx) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (!triggered) {
                            if (dragOffsetPx.value >= maxDragPx * 0.72f) {
                                triggerComplete()
                            } else {
                                scope.launch {
                                    dragOffsetPx.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMedium,
                                        ),
                                    )
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        if (!triggered) {
                            scope.launch {
                                dragOffsetPx.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                            }
                        }
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        if (!triggered) {
                            scope.launch {
                                val next = (dragOffsetPx.value + dragAmount).coerceIn(0f, maxDragPx)
                                dragOffsetPx.snapTo(next)
                            }
                        }
                    },
                )
            }
            .testTag(testTag),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Monochrome progress fill behind thumb
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(
                    with(density) {
                        (thumbSizePx + edgePaddingPx * 2f + dragOffsetPx.value).toDp()
                    },
                )
                .clip(CircleShape)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.22f * progress + 0.06f),
                        ),
                    ),
                ),
        )

        // Centered prompt fading cleanly under drag
        Text(
            text = text,
            fontFamily = JioHotstarFontFamily,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.01).em,
            color = KryptonOnbColors.Title.copy(alpha = (1f - progress * 1.6f).coerceIn(0f, 1f)),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(start = 34.dp),
        )

        // Draggable white capsule thumb with animated double chevrons
        Box(
            modifier = Modifier
                .offset { IntOffset((edgePaddingPx + dragOffsetPx.value).roundToInt(), 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(KryptonOnbColors.ButtonPrimaryBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.DoubleArrow,
                contentDescription = null,
                tint = KryptonOnbColors.ButtonPrimaryText,
                modifier = Modifier
                    .size(22.dp)
                    .offset(x = (if (progress < 0.05f && !triggered) chevronOffsetDp else 0f).dp),
            )
        }
    }
}

@Composable
internal fun KryptonOnbSwitchCard(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String = "",
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = MochyMotion.SpringGentle,
        label = "onbSwitchCardScale",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (checked) 1.06f else 1f,
        animationSpec = MochyMotion.SpringSnappy,
        label = "onbSwitchIconScale",
    )
    val cardColor by animateColorAsState(
        targetValue = when {
            isPressed -> KryptonOnbColors.CardPressed
            else -> KryptonOnbColors.Card
        },
        animationSpec = tween(durationMillis = 180, easing = MochyMotion.EaseOut),
        label = "onbSwitchCardBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) {
            KryptonOnbColors.BorderActive.copy(alpha = 0.42f)
        } else {
            KryptonOnbColors.CardBorder.copy(alpha = 0.7f)
        },
        animationSpec = tween(durationMillis = 220, easing = MochyMotion.EaseOut),
        label = "onbSwitchCardBorder",
    )
    val iconBg by animateColorAsState(
        targetValue = if (checked) KryptonOnbColors.Title else KryptonOnbColors.CardElevated,
        animationSpec = tween(durationMillis = 220, easing = MochyMotion.EaseOut),
        label = "onbSwitchIconBg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (checked) KryptonOnbColors.ButtonPrimaryText else KryptonOnbColors.Muted,
        animationSpec = tween(durationMillis = 220, easing = MochyMotion.EaseOut),
        label = "onbSwitchIconTint",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onCheckedChange(!checked) },
            )
            .testTag(testTag),
        shape = RoundedCornerShape(18.dp),
        color = cardColor,
        border = BorderStroke(width = if (checked) 1.2.dp else 1.dp, color = borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .scale(iconScale)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = JioHotstarFontFamily,
                    color = KryptonOnbColors.Title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.02).em,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = description,
                    fontFamily = JioHotstarFontFamily,
                    color = KryptonOnbColors.Muted,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                )
            }

            Spacer(Modifier.width(12.dp))

            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = KryptonOnbColors.ButtonPrimaryText,
                    checkedTrackColor = KryptonOnbColors.Title,
                    uncheckedThumbColor = KryptonOnbColors.Subtitle,
                    uncheckedTrackColor = KryptonOnbColors.CardPressed,
                    uncheckedBorderColor = KryptonOnbColors.CardBorder,
                ),
            )
        }
    }
}

@DayNightPreview
@Composable
private fun KryptonOnbSwitchCardPreview() {
    KryptonPlayerTheme {
        KryptonOnbSwitchCard(
            icon = Icons.Rounded.Settings,
            title = "Preview Setting",
            description = "Quick toggle description for the preview panel",
            checked = true,
            onCheckedChange = {},
            testTag = "onboarding_preview_switch",
        )
    }
}
