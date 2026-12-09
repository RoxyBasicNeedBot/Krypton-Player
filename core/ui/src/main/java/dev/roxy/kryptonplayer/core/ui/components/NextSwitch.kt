package dev.roxy.kryptonplayer.core.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.PreviewLightDark
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.core.ui.theme.LocalIsDarkTheme

@Composable
fun NextSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    checkedIcon: ImageVector = NextIcons.Check,
) {
    val isDark = LocalIsDarkTheme.current
    val thumbContent: (@Composable () -> Unit)? = if (checked) {
        {
            Icon(
                imageVector = checkedIcon,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        }
    } else {
        null
    }

    val colors = if (isDark) {
        SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = Color(0xFF565B68),
            checkedBorderColor = Color(0xFF6B707F),
            checkedIconColor = Color(0xFF141519),
            uncheckedThumbColor = Color(0xFF8E939E),
            uncheckedTrackColor = Color.Transparent,
            uncheckedBorderColor = Color(0xFF424652),
            disabledCheckedThumbColor = Color.White.copy(alpha = 0.45f),
            disabledCheckedTrackColor = Color(0xFF3A3D47),
            disabledUncheckedThumbColor = Color(0xFF626670),
            disabledUncheckedTrackColor = Color.Transparent,
            disabledUncheckedBorderColor = Color(0xFF2B2E36),
        )
    } else {
        SwitchDefaults.colors()
    }

    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        thumbContent = thumbContent,
    )
}

@PreviewLightDark
@Composable
private fun NextSwitchPreview() {
    KryptonPlayerTheme {
        NextSwitch(
            checked = true,
            onCheckedChange = {},
        )
    }
}
