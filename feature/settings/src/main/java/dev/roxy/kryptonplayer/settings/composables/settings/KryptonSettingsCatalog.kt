// Ported and adapted from Mochi Music v10.4.0 (commit 5812043e, GPL-3.0):
// ui/screens/settings/SettingsCatalog.kt & ui/screens/settings/SettingsRecommendations.kt
// Copyright (c) Mochy Music contributors. Adapted for Krypton Player under GPL-3.0.

package dev.roxy.kryptonplayer.settings.composables.settings

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsHighlight
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.Setting
import dev.roxy.kryptonplayer.settings.composables.SettingsIconAnimation

internal const val SETTINGS_DIRECTORY_PREFS = "krypton_settings_directory_prefs"
private const val KEY_GRID_VIEW = "settings_grid_view_enabled"
private const val KEY_DISMISSED_TIPS = "settings_dismissed_recommendations"
private const val KEY_HIDE_TIPS_CARD = "settings_hide_recommendations_card"

internal fun readSettingsGridViewPref(context: Context): Boolean = runCatching {
    context.getSharedPreferences(SETTINGS_DIRECTORY_PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_GRID_VIEW, true)
}.getOrDefault(true)

internal fun writeSettingsGridViewPref(context: Context, isGridView: Boolean) {
    runCatching {
        context.getSharedPreferences(SETTINGS_DIRECTORY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_GRID_VIEW, isGridView)
            .apply()
    }
}

internal fun readDismissedRecommendations(context: Context): Set<String> = runCatching {
    val stored = context.getSharedPreferences(SETTINGS_DIRECTORY_PREFS, Context.MODE_PRIVATE)
        .getStringSet(KEY_DISMISSED_TIPS, emptySet())
    if (stored != null) HashSet(stored) else emptySet()
}.getOrDefault(emptySet())

internal fun dismissRecommendationPref(context: Context, id: String): Set<String> {
    val updated = HashSet(readDismissedRecommendations(context))
    updated.add(id)
    runCatching {
        context.getSharedPreferences(SETTINGS_DIRECTORY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_DISMISSED_TIPS, HashSet(updated))
            .apply()
    }
    return updated
}

internal fun readHideRecommendationsCard(context: Context): Boolean = runCatching {
    context.getSharedPreferences(SETTINGS_DIRECTORY_PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_HIDE_TIPS_CARD, false)
}.getOrDefault(false)

internal fun writeHideRecommendationsCard(context: Context, hidden: Boolean) {
    runCatching {
        context.getSharedPreferences(SETTINGS_DIRECTORY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HIDE_TIPS_CARD, hidden)
            .apply()
    }
}

internal fun resetRecommendationsPrefs(context: Context) {
    runCatching {
        context.getSharedPreferences(SETTINGS_DIRECTORY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_DISMISSED_TIPS)
            .putBoolean(KEY_HIDE_TIPS_CARD, false)
            .apply()
    }
}

/**
 * Decorative artwork slot matched to Mochi Music v10.4.0's drawWithCache grid card illustrations.
 */
internal enum class KryptonGridArtwork {
    AUDIO_EQ,
    PLAYER_TRIANGLE,
    DECODER_CUBE,
    SUBTITLE_LINES,
    LYRICS_CARD,
    GESTURES_FRAMES,
    APPEARANCE_PALETTE,
    MODULES_PUZZLE,
    MEDIA_LIBRARY_CHEVRON,
    GENERAL_GEAR,
    DISCORD_NODES,
    WATCH_PARTY_SHIELD,
    STORAGE_SLABS,
    STATS_WAVEFORM,
    BACKUP_STACK,
    UPDATES_ARROW,
    ABOUT_DIAMOND,
}

@Immutable
internal data class KryptonSettingsItem(
    val id: String,
    val title: String,
    val shortTitle: String,
    val subtitle: String,
    val shortSubtitle: String,
    val keywords: String = "",
    val categoryLabel: String? = null,
    @DrawableRes val iconRes: Int,
    val iconTint: Color = Color(0xFFF4F5F8),
    val iconBadgeColor: Color = Color(0xFF21232B),
    val animation: SettingsIconAnimation = SettingsIconAnimation.BOUNCE,
    val artwork: KryptonGridArtwork = KryptonGridArtwork.GENERAL_GEAR,
    val isLoading: Boolean = false,
    val hasBadgeDot: Boolean = false,
    val testTag: String,
    val onClick: () -> Unit,
)

@Immutable
internal data class KryptonSettingsGroup(
    val id: String,
    val title: String,
    val items: List<KryptonSettingsItem>,
)

@Immutable
internal data class KryptonRecommendedTip(
    val id: String,
    val title: String,
    val pageLabel: String,
    val detail: String,
    @DrawableRes val iconRes: Int,
    val accentTint: Color,
    val setting: Setting,
    val highlightKey: String? = null,
    val onClick: () -> Unit,
)

@Immutable
internal data class KryptonLocalizedLabels(
    val appearanceName: String,
    val mediaLibraryName: String,
    val mediaLibraryDesc: String,
    val playerName: String,
    val playerDesc: String,
    val gesturesName: String,
    val gesturesDesc: String,
    val audioName: String,
    val audioDesc: String,
    val decoderName: String,
    val decoderDesc: String,
    val subtitleName: String,
    val subtitleDesc: String,
    val generalName: String,
    val generalDesc: String,
    val aboutName: String,
)

internal fun formatUpdateSubtitle(updateState: UpdateState, appVersion: String): String {
    return when (val state = updateState) {
        is UpdateState.Checking -> "Checking for updates..."
        is UpdateState.Available -> "Update v${state.info.versionName} available"
        is UpdateState.Downloading -> {
            if (state.progress in 0..100) "Downloading ${state.progress}%" else "Downloading update..."
        }
        is UpdateState.ReadyToInstall -> "Tap to install downloaded update"
        else -> "Current version v$appVersion"
    }
}

internal fun buildKryptonSettingsLookup(
    labels: KryptonLocalizedLabels,
    updateState: UpdateState,
    appVersion: String,
    onItemClick: (Setting) -> Unit,
    onUpdateAction: () -> Unit,
): Map<String, KryptonSettingsItem> {
    val isChecking = updateState is UpdateState.Checking
    val hasUpdateBadge = updateState is UpdateState.Available || updateState is UpdateState.ReadyToInstall
    val updateSubtitle = formatUpdateSubtitle(updateState, appVersion)
    val shortUpdateSubtitle = when (val state = updateState) {
        is UpdateState.Checking -> "Checking..."
        is UpdateState.Available -> "v${state.info.versionName} ready"
        is UpdateState.Downloading -> if (state.progress in 0..100) "${state.progress}%" else "Downloading..."
        is UpdateState.ReadyToInstall -> "Ready to install"
        else -> "v$appVersion"
    }

    val all = listOf(
        KryptonSettingsItem(
            id = "appearance",
            title = labels.appearanceName,
            shortTitle = labels.appearanceName,
            subtitle = "Pure black, palettes, font & slider",
            shortSubtitle = "Themes, font & slider",
            keywords = "theme dark amoled pure black dynamic color slider font high contrast palette",
            iconRes = SettingsR.drawable.mochy10_palette,
            iconBadgeColor = Color(0xFF23252C),
            animation = SettingsIconAnimation.PULSE,
            artwork = KryptonGridArtwork.APPEARANCE_PALETTE,
            testTag = "setting_appearance",
            onClick = { onItemClick(Setting.APPEARANCE) },
        ),
        KryptonSettingsItem(
            id = "modules",
            title = "Modules",
            shortTitle = "Modules",
            subtitle = "Look packs, AGSL glass shaders & providers",
            shortSubtitle = "Themes & shader packs",
            keywords = "modules module pack zip pearmochy mochy look theme agsl shader liquid glass import github",
            iconRes = SettingsR.drawable.mochy10_puzzle,
            iconBadgeColor = Color(0xFF2E2A19),
            animation = SettingsIconAnimation.BOUNCE,
            artwork = KryptonGridArtwork.MODULES_PUZZLE,
            testTag = "setting_modules",
            onClick = { onItemClick(Setting.MODULES) },
        ),
        KryptonSettingsItem(
            id = "media_library",
            title = labels.mediaLibraryName,
            shortTitle = "Library",
            subtitle = labels.mediaLibraryDesc,
            shortSubtitle = "Folders & thumbnails",
            keywords = "folders hidden directories thumbnails first frame hybrid last played scan library sort",
            iconRes = SettingsR.drawable.mochy10_folder,
            iconBadgeColor = Color(0xFF1F2B21),
            animation = SettingsIconAnimation.GROW,
            artwork = KryptonGridArtwork.MEDIA_LIBRARY_CHEVRON,
            testTag = "setting_media_library",
            onClick = { onItemClick(Setting.MEDIA_LIBRARY) },
        ),
        KryptonSettingsItem(
            id = "storage",
            title = "Storage & Cache",
            shortTitle = "Storage",
            subtitle = "Manage downloads, cache & local storage",
            shortSubtitle = "Cache cleanup & usage",
            keywords = "storage telegram cache disk space clear downloads",
            iconRes = SettingsR.drawable.mochy10_storage,
            iconBadgeColor = Color(0xFF212833),
            animation = SettingsIconAnimation.SWIPE,
            artwork = KryptonGridArtwork.STORAGE_SLABS,
            testTag = "setting_storage",
            onClick = { onItemClick(Setting.STORAGE) },
        ),
        KryptonSettingsItem(
            id = "player",
            title = labels.playerName,
            shortTitle = labels.playerName,
            subtitle = labels.playerDesc,
            shortSubtitle = "Playback, aspect & HDR",
            keywords = "pip picture in picture autoplay speed background orientation resume seekbar thumbnails aspect ratio crop fit fill gamma contrast brightness saturation intro skip outro anime4k mpv shader video color",
            iconRes = SettingsR.drawable.mochy10_play,
            iconBadgeColor = Color(0xFF262230),
            animation = SettingsIconAnimation.BOUNCE,
            artwork = KryptonGridArtwork.PLAYER_TRIANGLE,
            testTag = "setting_player",
            onClick = { onItemClick(Setting.PLAYER) },
        ),
        KryptonSettingsItem(
            id = "gestures",
            title = labels.gesturesName,
            shortTitle = labels.gesturesName,
            subtitle = labels.gesturesDesc,
            shortSubtitle = "Swipes, taps & zoom",
            keywords = "swipe seek volume brightness double tap pinch zoom pan long press sensitivity gesture hold 2x",
            iconRes = SettingsR.drawable.mochy10_swipe,
            iconBadgeColor = Color(0xFF25262C),
            animation = SettingsIconAnimation.SWIPE,
            artwork = KryptonGridArtwork.GESTURES_FRAMES,
            testTag = "setting_gestures",
            onClick = { onItemClick(Setting.GESTURES) },
        ),
        KryptonSettingsItem(
            id = "audio",
            title = labels.audioName,
            shortTitle = labels.audioName,
            subtitle = labels.audioDesc,
            shortSubtitle = "Boost, EQ & focus",
            keywords = "volume boost equalizer audio focus headset bluetooth track language dolby spatial loudness",
            iconRes = SettingsR.drawable.mochy10_equalizer,
            iconBadgeColor = Color(0xFF202A1F),
            animation = SettingsIconAnimation.BOUNCE,
            artwork = KryptonGridArtwork.AUDIO_EQ,
            testTag = "setting_audio",
            onClick = { onItemClick(Setting.AUDIO) },
        ),
        KryptonSettingsItem(
            id = "decoder",
            title = labels.decoderName,
            shortTitle = labels.decoderName,
            subtitle = labels.decoderDesc,
            shortSubtitle = "HW+, mpv & Anime4K",
            keywords = "hardware software hw hw+ sw libmpv mpv ffmpeg priority codecs hdr anime4k upscaling shader gpu",
            iconRes = SettingsR.drawable.mochy10_memory,
            iconBadgeColor = Color(0xFF24262E),
            animation = SettingsIconAnimation.SLIDE_UP,
            artwork = KryptonGridArtwork.DECODER_CUBE,
            testTag = "setting_decoder",
            onClick = { onItemClick(Setting.DECODER) },
        ),
        KryptonSettingsItem(
            id = "subtitle",
            title = labels.subtitleName,
            shortTitle = labels.subtitleName,
            subtitle = labels.subtitleDesc,
            shortSubtitle = "Font, ASS & translate",
            keywords = "subtitle subtitles ass ssa srt font size bold encoding charset caption ai translate cache styling",
            iconRes = SettingsR.drawable.mochy10_translate,
            iconBadgeColor = Color(0xFF1D2C2F),
            animation = SettingsIconAnimation.PULSE,
            artwork = KryptonGridArtwork.SUBTITLE_LINES,
            testTag = "setting_subtitle",
            onClick = { onItemClick(Setting.SUBTITLE) },
        ),
        KryptonSettingsItem(
            id = "lyrics",
            title = "Lyrics",
            shortTitle = "Lyrics",
            subtitle = "Karaoke live glow, blur, providers & font size",
            shortSubtitle = "Karaoke & providers",
            keywords = "lyrics karaoke lrclib betterlyrics kugou paxsenix netease romanize line spacing auto scroll blur glow",
            iconRes = SettingsR.drawable.mochy10_lyrics,
            iconBadgeColor = Color(0xFF1E2630),
            animation = SettingsIconAnimation.PULSE,
            artwork = KryptonGridArtwork.LYRICS_CARD,
            testTag = "setting_lyrics",
            onClick = { onItemClick(Setting.LYRICS) },
        ),
        KryptonSettingsItem(
            id = "watch_party",
            title = "Watch Party",
            shortTitle = "Watch Party",
            subtitle = "Telegram Cloud & synchronized playback",
            shortSubtitle = "Telegram rooms & sync",
            keywords = "watch party telegram cloud tdlib room stream together sync friends",
            iconRes = SettingsR.drawable.mochy10_cast_connected,
            iconBadgeColor = Color(0xFF2E261C),
            animation = SettingsIconAnimation.PULSE,
            artwork = KryptonGridArtwork.WATCH_PARTY_SHIELD,
            testTag = "setting_watch_party",
            onClick = { onItemClick(Setting.WATCH_PARTY) },
        ),
        KryptonSettingsItem(
            id = "discord",
            title = "Discord Rich Presence",
            shortTitle = "Discord RPC",
            subtitle = "Live Watching status, profile & custom RPC layout",
            shortSubtitle = "Live status & OAuth",
            keywords = "discord rpc rich presence status watching playing profile oauth activity custom buttons",
            iconRes = SettingsR.drawable.mochy10_discord,
            iconBadgeColor = Color(0xFF242B20),
            animation = SettingsIconAnimation.PULSE,
            artwork = KryptonGridArtwork.DISCORD_NODES,
            testTag = "setting_discord",
            onClick = { onItemClick(Setting.DISCORD) },
        ),
        KryptonSettingsItem(
            id = "general",
            title = labels.generalName,
            shortTitle = labels.generalName,
            subtitle = labels.generalDesc,
            shortSubtitle = "Reset & maintenance",
            keywords = "general reset preferences clear thumbnail cache onboarding user profile mochy maintenance",
            iconRes = SettingsR.drawable.mochy10_settings,
            iconBadgeColor = Color(0xFF232631),
            animation = SettingsIconAnimation.PULSE,
            artwork = KryptonGridArtwork.GENERAL_GEAR,
            testTag = "setting_general",
            onClick = { onItemClick(Setting.GENERAL) },
        ),
        KryptonSettingsItem(
            id = "stats",
            title = "Statistics",
            shortTitle = "Statistics",
            subtitle = "Watch history & folder breakdown",
            shortSubtitle = "History & watch time",
            keywords = "stats statistics wrapped watch time history total played analytics",
            iconRes = SettingsR.drawable.mochy10_stats,
            iconBadgeColor = Color(0xFF1E2931),
            animation = SettingsIconAnimation.GROW,
            artwork = KryptonGridArtwork.STATS_WAVEFORM,
            testTag = "setting_stats",
            onClick = { onItemClick(Setting.STATS) },
        ),
        KryptonSettingsItem(
            id = "backup_restore",
            title = "Backup & Restore",
            shortTitle = "Backup",
            subtitle = "Export, import & migrate preferences",
            shortSubtitle = "Export & import ZIP",
            keywords = "backup restore zip export import history database migrate settings",
            iconRes = SettingsR.drawable.mochy10_backup,
            iconBadgeColor = Color(0xFF262133),
            animation = SettingsIconAnimation.SLIDE_UP,
            artwork = KryptonGridArtwork.BACKUP_STACK,
            testTag = "setting_backup_restore",
            onClick = { onItemClick(Setting.BACKUP_RESTORE) },
        ),
        KryptonSettingsItem(
            id = "updates",
            title = "Updates",
            shortTitle = "Updates",
            subtitle = updateSubtitle,
            shortSubtitle = shortUpdateSubtitle,
            keywords = "update updates check version release changelog download install apk",
            iconRes = SettingsR.drawable.mochy10_update,
            iconBadgeColor = if (hasUpdateBadge) Color(0xFF1D332E) else Color(0xFF1E2726),
            animation = SettingsIconAnimation.SLIDE_UP,
            artwork = KryptonGridArtwork.UPDATES_ARROW,
            isLoading = isChecking,
            hasBadgeDot = hasUpdateBadge,
            testTag = "setting_check_updates",
            onClick = onUpdateAction,
        ),
        KryptonSettingsItem(
            id = "about",
            title = labels.aboutName,
            shortTitle = labels.aboutName,
            subtitle = "Lead developer, contributors, support & licenses",
            shortSubtitle = "Credits & licenses",
            keywords = "about roxy github telegram credits libraries open source license licenses gpl mochy mochi music",
            iconRes = SettingsR.drawable.mochy10_license,
            iconBadgeColor = Color(0xFF2B251D),
            animation = SettingsIconAnimation.PULSE,
            artwork = KryptonGridArtwork.ABOUT_DIAMOND,
            testTag = "setting_about",
            onClick = { onItemClick(Setting.ABOUT) },
        ),
    )

    return all.associateBy { it.id }
}

internal fun buildListSettingsGroups(
    lookup: Map<String, KryptonSettingsItem>,
): List<KryptonSettingsGroup> {
    fun pick(vararg ids: String): List<KryptonSettingsItem> = ids.mapNotNull { lookup[it] }
    return listOf(
        KryptonSettingsGroup(
            id = "group_customisation",
            title = "Customisation & Library",
            items = pick("appearance", "modules", "media_library", "storage"),
        ),
        KryptonSettingsGroup(
            id = "group_playback",
            title = "Playback & Video",
            items = pick("player", "gestures", "audio", "decoder", "subtitle", "lyrics"),
        ),
        KryptonSettingsGroup(
            id = "group_integrations",
            title = "Social & Cloud",
            items = pick("watch_party", "discord"),
        ),
        KryptonSettingsGroup(
            id = "group_system",
            title = "System & Data",
            items = pick("general", "stats", "backup_restore"),
        ),
        KryptonSettingsGroup(
            id = "group_about",
            title = "Updates, Credits & About",
            items = pick("updates", "about"),
        ),
    )
}

internal fun buildKryptonRecommendations(
    onItemClick: (Setting) -> Unit,
): List<KryptonRecommendedTip> {
    fun tip(
        id: String,
        title: String,
        pageLabel: String,
        detail: String,
        @DrawableRes iconRes: Int,
        accentTint: Color,
        setting: Setting,
        highlightKey: String? = null,
    ) = KryptonRecommendedTip(
        id = id,
        title = title,
        pageLabel = pageLabel,
        detail = detail,
        iconRes = iconRes,
        accentTint = accentTint,
        setting = setting,
        highlightKey = highlightKey,
        onClick = {
            highlightKey?.let { MochiSettingsHighlight.trigger(it) }
            onItemClick(setting)
        },
    )

    return listOf(
        tip(
            id = "rec_modules_hub",
            title = "Explore Look & Shader Modules",
            pageLabel = "modules",
            detail = "Import .kryptonmodule.zip or .mochyymodule.zip packs safely",
            iconRes = SettingsR.drawable.mochy10_puzzle,
            accentTint = Color(0xFFF2D14B),
            setting = Setting.MODULES,
        ),
        tip(
            id = "rec_discord_rpc",
            title = "Connect Discord Rich Presence",
            pageLabel = "discord",
            detail = "Share live watching status & episode progress",
            iconRes = SettingsR.drawable.mochy10_discord,
            accentTint = Color(0xFF9EB58F),
            setting = Setting.DISCORD,
            highlightKey = "discord_rpc_toggle",
        ),
        tip(
            id = "rec_decoder_hdr",
            title = "Tune Hardware Decoder & HDR",
            pageLabel = "decoder",
            detail = "Balance HW+, libmpv & Anime4K rendering",
            iconRes = SettingsR.drawable.mochy10_memory,
            accentTint = Color(0xFF9DA7C7),
            setting = Setting.DECODER,
            highlightKey = "decoder_priority",
        ),
        tip(
            id = "rec_subtitle_style",
            title = "Customize Subtitle Styling",
            pageLabel = "subtitle",
            detail = "Font size, ASS/SSA fidelity & AI translation",
            iconRes = SettingsR.drawable.mochy10_translate,
            accentTint = Color(0xFF88BBC2),
            setting = Setting.SUBTITLE,
            highlightKey = "subtitle_appearance",
        ),
        tip(
            id = "rec_watch_party",
            title = "Start a Watch Party",
            pageLabel = "watch party",
            detail = "Sync playback over Telegram Cloud rooms",
            iconRes = SettingsR.drawable.mochy10_cast_connected,
            accentTint = Color(0xFFC5A880),
            setting = Setting.WATCH_PARTY,
        ),
        tip(
            id = "rec_backup_restore",
            title = "Backup & Restore Your Setup",
            pageLabel = "backup & restore",
            detail = "Export preferences, history & database safely",
            iconRes = SettingsR.drawable.mochy10_backup,
            accentTint = Color(0xFFB39FD4),
            setting = Setting.BACKUP_RESTORE,
        ),
    )
}

internal fun buildSubSettingsCatalog(onItemClick: (Setting) -> Unit): List<KryptonSettingsItem> {
    fun sub(
        title: String,
        subtitle: String,
        categoryLabel: String,
        keywords: String,
        setting: Setting,
        highlightKey: String,
        @DrawableRes iconRes: Int,
        animation: SettingsIconAnimation = SettingsIconAnimation.SWIPE,
    ) = KryptonSettingsItem(
        id = "sub_$highlightKey",
        title = title,
        shortTitle = title,
        subtitle = "$categoryLabel · $subtitle",
        shortSubtitle = subtitle,
        keywords = keywords,
        categoryLabel = categoryLabel,
        iconRes = iconRes,
        animation = animation,
        testTag = "sub_setting_$highlightKey",
        onClick = {
            MochiSettingsHighlight.trigger(highlightKey)
            onItemClick(setting)
        },
    )

    return listOf(
        // Appearance
        sub(
            title = "Player Slider Style",
            subtitle = "Standard, Wavy, Thick or Simple seekbar",
            categoryLabel = "Appearance",
            keywords = "slider seekbar wavy thick simple standard",
            setting = Setting.APPEARANCE,
            highlightKey = "appearance_slider_style",
            iconRes = SettingsR.drawable.mochy10_tune,
        ),
        sub(
            title = "Pure AMOLED Black & Palette",
            subtitle = "OLED pitch black, high contrast, dynamic colors & fonts",
            categoryLabel = "Appearance",
            keywords = "pure black oled amoled theme palette dynamic colors system font high contrast",
            setting = Setting.APPEARANCE,
            highlightKey = "appearance_theme_colors",
            iconRes = SettingsR.drawable.mochy10_palette,
            animation = SettingsIconAnimation.PULSE,
        ),
        // Player
        sub(
            title = "Autoplay & Background Play",
            subtitle = "Play next video automatically or keep playing in background",
            categoryLabel = "Player",
            keywords = "autoplay next background audio play resume pip picture in picture",
            setting = Setting.PLAYER,
            highlightKey = "player_playback",
            iconRes = SettingsR.drawable.mochy10_auto_play,
            animation = SettingsIconAnimation.BOUNCE,
        ),
        sub(
            title = "Default Playback Speed & Seekbar Previews",
            subtitle = "Adjust speed, timeout & seekbar thumbnails",
            categoryLabel = "Player",
            keywords = "playback speed timeout auto hide seekbar thumbnails orientation",
            setting = Setting.PLAYER,
            highlightKey = "player_interface",
            iconRes = SettingsR.drawable.mochy10_speed,
        ),
        sub(
            title = "Buffer & Speed Indicator (Mbps)",
            subtitle = "Toggle live cache & Mbps speed beside the pause button",
            categoryLabel = "Player",
            keywords = "buffer buffering cache speed mbps kbps network indicator pause",
            setting = Setting.PLAYER,
            highlightKey = "player_interface",
            iconRes = SettingsR.drawable.mochy10_speed,
        ),
        sub(
            title = "Aspect Ratio & Screen Fit",
            subtitle = "Fit, Crop, Fill, 16:9, 4:3 & pan preferences",
            categoryLabel = "Player",
            keywords = "aspect ratio fit crop fill stretch zoom 16:9 4:3 ultrawide video size",
            setting = Setting.PLAYER,
            highlightKey = "player_interface",
            iconRes = SettingsR.drawable.mochy10_discover_tune,
        ),
        sub(
            title = "Video Color: Brightness, Contrast & Gamma",
            subtitle = "Tune image gamma, contrast, brightness & saturation",
            categoryLabel = "Player",
            keywords = "gamma contrast brightness saturation hue color grading eq video mpv",
            setting = Setting.PLAYER,
            highlightKey = "player_interface",
            iconRes = SettingsR.drawable.mochy10_tune,
        ),
        sub(
            title = "Intro & Outro Skip",
            subtitle = "Auto-skip openings, endings & recaps",
            categoryLabel = "Player",
            keywords = "intro skip outro ending opening recap anime chapters skip",
            setting = Setting.PLAYER,
            highlightKey = "player_playback",
            iconRes = SettingsR.drawable.mochy10_auto_play,
            animation = SettingsIconAnimation.BOUNCE,
        ),
        // Gestures
        sub(
            title = "Swipe Seek & Sensitivity",
            subtitle = "Horizontal drag seeking & sensitivity multiplier",
            categoryLabel = "Gestures",
            keywords = "seek swipe drag horizontal sensitivity",
            setting = Setting.GESTURES,
            highlightKey = "gesture_seek",
            iconRes = SettingsR.drawable.mochy10_swipe,
        ),
        sub(
            title = "Brightness & Volume Swipes",
            subtitle = "Vertical edge gestures & drag sensitivity",
            categoryLabel = "Gestures",
            keywords = "brightness volume vertical edge swipe",
            setting = Setting.GESTURES,
            highlightKey = "gesture_vertical",
            iconRes = SettingsR.drawable.mochy10_swipe,
        ),
        sub(
            title = "Double Tap, Zoom & Long Press Speed",
            subtitle = "Tap skip increment, pinch zoom & 2x hold speed",
            categoryLabel = "Gestures",
            keywords = "double tap pinch zoom pan long press speed increment",
            setting = Setting.GESTURES,
            highlightKey = "gesture_taps",
            iconRes = SettingsR.drawable.mochy10_touch_hold,
            animation = SettingsIconAnimation.BOUNCE,
        ),
        // Lyrics
        sub(
            title = "Lyrics Style Carousel",
            subtitle = "Live Karaoke, Synced Line-by-Line or Plain Text",
            categoryLabel = "Lyrics",
            keywords = "lyrics mode karaoke synced plain enhanced glow mochy",
            setting = Setting.LYRICS,
            highlightKey = "lyrics_style",
            iconRes = SettingsR.drawable.mochy10_lyrics,
            animation = SettingsIconAnimation.PULSE,
        ),
        sub(
            title = "Lyrics Text Size, Spacing & Blur",
            subtitle = "Typography scale, line gap & inactive blur",
            categoryLabel = "Lyrics",
            keywords = "lyrics font size spacing blur auto scroll click seek",
            setting = Setting.LYRICS,
            highlightKey = "lyrics_typography",
            iconRes = SettingsR.drawable.mochy10_lyrics,
        ),
        sub(
            title = "Lyrics Providers",
            subtitle = "LrcLib, BetterLyrics, Kugou, Paxsenix & NetEase",
            categoryLabel = "Lyrics",
            keywords = "provider lrclib betterlyrics kugou paxsenix netease",
            setting = Setting.LYRICS,
            highlightKey = "lyrics_providers",
            iconRes = SettingsR.drawable.mochy10_lyrics,
        ),
        // Audio, Decoder, Subtitle
        sub(
            title = "Volume Boost & Equalizer",
            subtitle = "Extra gain amplification, audio focus & headset pause",
            categoryLabel = "Audio",
            keywords = "volume boost gain equalizer focus system volume headset",
            setting = Setting.AUDIO,
            highlightKey = "audio_controls",
            iconRes = SettingsR.drawable.mochy10_equalizer,
            animation = SettingsIconAnimation.BOUNCE,
        ),
        sub(
            title = "Hardware vs Software Decoder",
            subtitle = "Priority between HW+, MediaCodec & FFmpeg/libmpv",
            categoryLabel = "Decoder",
            keywords = "decoder hardware software hw hw+ sw priority libmpv mpv ffmpeg codec",
            setting = Setting.DECODER,
            highlightKey = "decoder_priority",
            iconRes = SettingsR.drawable.mochy10_memory,
        ),
        sub(
            title = "Anime4K & mpv Video Shaders",
            subtitle = "Shader presets, GPU decoding & upscaling",
            categoryLabel = "Decoder",
            keywords = "anime4k mpv libmpv shader glsl upscale gpu hw hdr tone mapping",
            setting = Setting.DECODER,
            highlightKey = "decoder_priority",
            iconRes = SettingsR.drawable.mochy10_memory,
            animation = SettingsIconAnimation.GROW,
        ),
        sub(
            title = "Subtitle Style & AI Translation",
            subtitle = "Font, bold text, encoding & cached translations",
            categoryLabel = "Subtitle",
            keywords = "subtitle font size bold encoding charset ass ssa srt translation caption",
            setting = Setting.SUBTITLE,
            highlightKey = "subtitle_appearance",
            iconRes = SettingsR.drawable.mochy10_translate,
            animation = SettingsIconAnimation.PULSE,
        ),
        // Media Library & Storage
        sub(
            title = "Folders & Thumbnail Generation",
            subtitle = "Hidden folders, thumbnail extraction strategy & sorting",
            categoryLabel = "Media Library",
            keywords = "folders directories hidden thumbnail strategy hybrid first frame",
            setting = Setting.MEDIA_LIBRARY,
            highlightKey = "library_folders",
            iconRes = SettingsR.drawable.mochy10_folder,
            animation = SettingsIconAnimation.GROW,
        ),
        sub(
            title = "Telegram Cache Cleanup",
            subtitle = "Inspect disk usage and clear cached videos, thumbnails & metadata",
            categoryLabel = "Storage",
            keywords = "telegram cache clear usage storage cleanup",
            setting = Setting.STORAGE,
            highlightKey = "storage_cache",
            iconRes = SettingsR.drawable.mochy10_storage,
        ),
        // Social, System, Stats, Backup, About
        sub(
            title = "Telegram Cloud & Watch Party Rooms",
            subtitle = "Synchronized streaming & shared room playback",
            categoryLabel = "Watch Party",
            keywords = "telegram cloud tdlib watch party room sync stream together",
            setting = Setting.WATCH_PARTY,
            highlightKey = "watch_party_rooms",
            iconRes = SettingsR.drawable.mochy10_cast_connected,
            animation = SettingsIconAnimation.PULSE,
        ),
        sub(
            title = "Discord Rich Presence Toggle & Customization",
            subtitle = "Live Watching activity, quality placeholders & buttons",
            categoryLabel = "Discord",
            keywords = "discord rpc rich presence status oauth token watching playing",
            setting = Setting.DISCORD,
            highlightKey = "discord_rpc_toggle",
            iconRes = SettingsR.drawable.mochy10_discord,
            animation = SettingsIconAnimation.PULSE,
        ),
        sub(
            title = "Clear Thumbnail Cache & Reset Settings",
            subtitle = "Housekeeping & factory preference restore",
            categoryLabel = "General",
            keywords = "reset clear thumbnail cache default preferences",
            setting = Setting.GENERAL,
            highlightKey = "general_maintenance",
            iconRes = SettingsR.drawable.mochy10_replay,
            animation = SettingsIconAnimation.PULSE,
        ),
        sub(
            title = "Watch History & Analytics",
            subtitle = "Total watch time, streaks & folder breakdown",
            categoryLabel = "Statistics",
            keywords = "stats statistics watch time history wrapped analytics",
            setting = Setting.STATS,
            highlightKey = "stats_overview",
            iconRes = SettingsR.drawable.mochy10_stats,
            animation = SettingsIconAnimation.GROW,
        ),
        sub(
            title = "Export & Import Backup Archive",
            subtitle = "Save or restore settings & playback database ZIP",
            categoryLabel = "Backup & Restore",
            keywords = "backup restore zip export import migrate database",
            setting = Setting.BACKUP_RESTORE,
            highlightKey = "backup_archive",
            iconRes = SettingsR.drawable.mochy10_backup,
            animation = SettingsIconAnimation.SLIDE_UP,
        ),
        sub(
            title = "Open Source Licenses & Credits",
            subtitle = "GPL-3.0 notices, attribution & libraries",
            categoryLabel = "About",
            keywords = "license licenses gpl open source credits github roxy contributors",
            setting = Setting.ABOUT,
            highlightKey = "about_licenses",
            iconRes = SettingsR.drawable.mochy10_license,
            animation = SettingsIconAnimation.PULSE,
        ),
    )
}
