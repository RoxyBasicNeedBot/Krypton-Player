package dev.roxy.kryptonplayer.core.ui.components

import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import dev.roxy.kryptonplayer.core.ui.R

/**
 * Shared registry of bundled 60fps Telegram Lottie animated emojis in `core/ui/res/raw`.
 * Used by both Watch Party QR backdrops and Watch Party live chat messages/reactions.
 */
object TelegramAnimatedEmojis {
    private fun normalize(raw: String): String =
        raw.trim().replace("\uFE0F", "").replace("\uFE0E", "")

    private val emojiToRawRes: Map<String, Int> = mapOf(
        normalize("🔥") to R.raw.anim_telegram_fire,
        normalize("❤️") to R.raw.anim_heart_like,
        normalize("❤") to R.raw.anim_heart_like,
        normalize("👍") to R.raw.anim_telegram_like,
        normalize("✨") to R.raw.anim_telegram_sparkles,
        normalize("⭐") to R.raw.anim_telegram_star,
        normalize("⚡") to R.raw.anim_telegram_bolt,
        normalize("🚀") to R.raw.anim_telegram_boost,
        normalize("💎") to R.raw.diamond,
        normalize("👑") to R.raw.crown,
        normalize("🏆") to R.raw.anim_telegram_cup,
        normalize("🎵") to R.raw.anim_telegram_music,
        normalize("🎉") to R.raw.anim_duck_learn,
        normalize("🤔") to R.raw.anim_duck_think,
        normalize("😢") to R.raw.anim_duck_sad,
        normalize("🐱") to R.raw.zoro_cat,
    )

    val quickChatReactions: List<String> = listOf("🔥", "❤️", "👍", "✨", "🚀", "🎉")

    val qrAnimatedPacks: List<List<Int>> = listOf(
        // Cinema & Hype
        listOf(
            R.raw.anim_telegram_fire,
            R.raw.anim_telegram_star,
            R.raw.anim_telegram_sparkles,
            R.raw.anim_heart_like,
            R.raw.anim_telegram_cup,
            R.raw.colorstar,
        ),
        // Telegram Ducks & Reactions
        listOf(
            R.raw.anim_duck_learn,
            R.raw.anim_telegram_boost,
            R.raw.anim_telegram_like,
            R.raw.anim_telegram_bolt,
            R.raw.zoro_cat,
            R.raw.anim_telegram_fire,
        ),
        // Crown & Vibes
        listOf(
            R.raw.crown,
            R.raw.diamond,
            R.raw.anim_telegram_music,
            R.raw.anim_telegram_star,
            R.raw.colorstar,
            R.raw.anim_telegram_sparkles,
        ),
        // Pure sparkles only
        emptyList(),
    )

    @RawRes
    fun resolveRawRes(rawMessage: String): Int? = emojiToRawRes[normalize(rawMessage)]
}

@Composable
fun TelegramAnimatedEmoji(
    @RawRes rawRes: Int,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    fallbackText: String = "",
    isPlaying: Boolean = true,
    iterations: Int = LottieConstants.IterateForever,
    speed: Float = 1f,
) {
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(rawRes))
    val progress by animateLottieCompositionAsState(
        composition = composition,
        isPlaying = isPlaying,
        iterations = iterations,
        speed = speed,
        restartOnPlay = true,
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        val comp = composition
        if (comp != null) {
            LottieAnimation(
                composition = comp,
                progress = { if (isPlaying) progress else 0f },
                modifier = Modifier.size(size),
            )
        } else if (fallbackText.isNotEmpty()) {
            Text(
                text = fallbackText,
                fontSize = (size.value * 0.68f).sp,
            )
        }
    }
}
