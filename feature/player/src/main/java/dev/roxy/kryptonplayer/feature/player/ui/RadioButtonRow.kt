package dev.roxy.kryptonplayer.feature.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun RadioButtonRow(
    modifier: Modifier = Modifier,
    selected: Boolean,
    text: String,
    onClick: () -> Unit,
) {
    FamMonochromeListRow(
        title = text,
        selected = selected,
        showRadio = true,
        onClick = onClick,
        modifier = modifier,
    )
}
