package dev.roxy.kryptonplayer.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme

private enum class OnboardingStep {
    Welcome,
    CinemaSetup,
    Permissions,
    PassFinale,
}

/**
 * Coordinates Krypton Player's 4-stage onboarding sequence:
 * Welcome Hero -> Tailor Your Cinema (Live Preferences) -> Permissions Hub -> Brushed-Silver Pass Finale.
 */
@Composable
fun KryptonOnboardingFlow(
    gesturesEnabled: Boolean,
    lyricsBlurEnabled: Boolean,
    autoPipEnabled: Boolean,
    onGesturesChanged: (Boolean) -> Unit,
    onLyricsBlurChanged: (Boolean) -> Unit,
    onAutoPipChanged: (Boolean) -> Unit,
    onStorageGranted: () -> Unit,
    onComplete: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val history = remember { mutableStateListOf(OnboardingStep.Welcome) }
    var isNavigatingBack by remember { mutableStateOf(false) }

    val currentStep = history.lastOrNull() ?: OnboardingStep.Welcome

    fun goForward(next: OnboardingStep) {
        if (history.lastOrNull() == next) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        isNavigatingBack = false
        history.add(next)
    }

    fun goBack() {
        if (history.size > 1 && currentStep != OnboardingStep.PassFinale) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            isNavigatingBack = true
            history.removeAt(history.lastIndex)
        }
    }

    BackHandler(enabled = history.size > 1 && currentStep != OnboardingStep.PassFinale) {
        goBack()
    }

    AnimatedContent(
        targetState = currentStep,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            if (isNavigatingBack) {
                (slideInHorizontally(tween(380, easing = MochyMotion.EaseOut)) { -it / 4 } +
                    scaleIn(tween(380, easing = MochyMotion.EaseOut), initialScale = 0.95f) +
                    fadeIn(tween(260, easing = MochyMotion.EaseOut)))
                    .togetherWith(
                        slideOutHorizontally(tween(340, easing = MochyMotion.EaseOut)) { it / 2 } +
                            fadeOut(tween(220, easing = MochyMotion.EaseInOut)),
                    )
            } else {
                (slideInHorizontally(tween(400, easing = MochyMotion.EaseOut)) { it / 3 } +
                    scaleIn(tween(400, easing = MochyMotion.EaseOut), initialScale = 0.97f) +
                    fadeIn(tween(280, easing = MochyMotion.EaseOut)))
                    .togetherWith(
                        slideOutHorizontally(tween(340, easing = MochyMotion.EaseOut)) { -it / 5 } +
                            scaleOut(tween(340, easing = MochyMotion.EaseOut), targetScale = 0.94f) +
                            fadeOut(tween(220, easing = MochyMotion.EaseInOut)),
                    )
            }
        },
        label = "kryptonOnboardingStepTransition",
    ) { step ->
        when (step) {
            OnboardingStep.Welcome -> WelcomeHeroStep(
                onNext = {
                    if (history.lastOrNull() == OnboardingStep.Welcome) {
                        goForward(OnboardingStep.CinemaSetup)
                    }
                },
            )

            OnboardingStep.CinemaSetup -> CinemaSetupStep(
                gesturesEnabled = gesturesEnabled,
                lyricsBlurEnabled = lyricsBlurEnabled,
                autoPipEnabled = autoPipEnabled,
                onGesturesChanged = { enabled ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onGesturesChanged(enabled)
                },
                onLyricsBlurChanged = { enabled ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onLyricsBlurChanged(enabled)
                },
                onAutoPipChanged = { enabled ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onAutoPipChanged(enabled)
                },
                onBack = ::goBack,
                onSkip = { goForward(OnboardingStep.PassFinale) },
                onNext = { goForward(OnboardingStep.Permissions) },
            )

            OnboardingStep.Permissions -> PermissionsSetupStep(
                onStorageGranted = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onStorageGranted()
                },
                onBack = ::goBack,
                onSkip = { goForward(OnboardingStep.PassFinale) },
                onNext = { goForward(OnboardingStep.PassFinale) },
            )

            OnboardingStep.PassFinale -> KryptonPassFinaleStep(
                onFinished = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onComplete()
                },
            )
        }
    }
}

@DayNightPreview
@Composable
private fun KryptonOnboardingFlowPreview() {
    KryptonPlayerTheme {
        KryptonOnboardingFlow(
            gesturesEnabled = true,
            lyricsBlurEnabled = true,
            autoPipEnabled = true,
            onGesturesChanged = {},
            onLyricsBlurChanged = {},
            onAutoPipChanged = {},
            onStorageGranted = {},
            onComplete = {},
        )
    }
}
