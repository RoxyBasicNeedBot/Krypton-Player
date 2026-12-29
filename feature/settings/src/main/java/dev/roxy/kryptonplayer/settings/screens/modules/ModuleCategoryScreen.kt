// Ported & adapted from Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
//   - ui/screens/settings/modules/ModuleCategoryScreen.kt
//   - ui/screens/settings/modules/ModuleList.kt
//   - ui/screens/settings/modules/ModuleParts.kt
package dev.roxy.kryptonplayer.settings.screens.modules

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCategory
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleEntry
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold

private enum class ShelfSort(val label: String) {
    YOURS("Your order"),
    NAME("Name"),
    RECENT("Recently added"),
}

@Composable
fun ModuleCategoryScreen(
    category: KryptonModuleCategory,
    onNavigateUp: () -> Unit,
    onModuleClick: (String) -> Unit,
    viewModel: ModulesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var sort by rememberSaveable { mutableStateOf(ShelfSort.YOURS) }
    var showFindSheet by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<KryptonModuleEntry?>(null) }

    LaunchedEffect(statusMessage) {
        val message = statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearStatusMessage()
    }

    val shelf = remember(entries, category) {
        entries.filter { it.category == category }
    }
    val sorted = remember(shelf, sort) {
        when (sort) {
            ShelfSort.YOURS -> shelf
            ShelfSort.NAME -> shelf.sortedBy { it.name.lowercase() }
            ShelfSort.RECENT -> shelf.sortedByDescending { it.addedAt }
        }
    }

    fun moveItem(index: Int, delta: Int) {
        val targetIndex = index + delta
        if (targetIndex !in sorted.indices) return
        if (sorted[index].enabled != sorted[targetIndex].enabled) return
        val mutable = sorted.toMutableList()
        val moved = mutable.removeAt(index)
        mutable.add(targetIndex, moved)
        viewModel.updateOrder(category, mutable.map { it.id })
    }

    MochySubSettingsScaffold(
        title = category.label,
        onBack = onNavigateUp,
    ) {
        if (shelf.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShelfSort.entries.forEach { option ->
                    LabChipPill(
                        label = option.label,
                        selected = sort == option,
                        onClick = { sort = option },
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        if (shelf.isEmpty()) {
            AddSlotCard(
                text = "Nothing here yet. Add one",
                compact = false,
                onClick = { showFindSheet = true },
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                sorted.forEachIndexed { index, entry ->
                    key(entry.id) {
                        val canReorder = sort == ShelfSort.YOURS && sorted.size > 1
                        val canMoveUp = canReorder && index > 0 && sorted[index - 1].enabled == entry.enabled
                        val canMoveDown = canReorder && index < sorted.lastIndex && sorted[index + 1].enabled == entry.enabled
                        ModuleCard(
                            entry = entry,
                            showReorder = canMoveUp || canMoveDown,
                            canMoveUp = canMoveUp,
                            canMoveDown = canMoveDown,
                            onMoveUp = { moveItem(index, -1) },
                            onMoveDown = { moveItem(index, 1) },
                            onToggle = { enabled -> viewModel.setEnabled(entry.id, enabled) },
                            onRemove = { removing = entry },
                            onClick = { onModuleClick(entry.id) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            AddSlotCard(
                text = "Add a module",
                compact = true,
                onClick = { showFindSheet = true },
            )
        }
    }

    if (showFindSheet) {
        FindModulesSheet(
            viewModel = viewModel,
            onDismiss = { showFindSheet = false },
            onAdded = { moduleId ->
                showFindSheet = false
                onModuleClick(moduleId)
            },
        )
    }

    removing?.let { entry ->
        RemoveModuleDialog(
            name = entry.name,
            onDismiss = { removing = null },
            onConfirm = {
                viewModel.remove(entry.id)
                removing = null
            },
        )
    }
}

@Composable
private fun LabChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) Color.White else Color(0xFF232327),
        animationSpec = tween(180),
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) Color.Black else Color.White,
        animationSpec = tween(180),
        label = "chipFg",
    )
    Row(
        modifier = Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun ModuleCard(
    entry: KryptonModuleEntry,
    showReorder: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val flairs = remember(entry) { displayModuleFlairs(entry) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 98.dp)
            .mochyPressBounce(interaction, pressedScale = 0.98f)
            .clip(RoundedCornerShape(26.dp))
            .background(ModuleRowColor)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(start = 18.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
    ) {
        ModuleLogo(entry = entry, size = 56.dp, cornerRatio = 0.24f)
        Spacer(Modifier.width(16.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 70.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        letterSpacing = (-0.6).sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ModuleStatusDot(
                            color = if (entry.enabled) StatusOn else StatusOff,
                            size = 7.dp,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (entry.enabled) "Enabled" else "Disabled",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                MochiSwitch(
                    checked = entry.enabled,
                    onCheckedChange = onToggle,
                    onTrackColor = StatusOn,
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    ModuleFlairRow(flairs = flairs.take(3), small = true)
                }
                if (showReorder || !entry.isBuiltIn) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showReorder) {
                            SmallActionCircle(
                                enabled = canMoveUp,
                                onClick = onMoveUp,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = "Move up",
                                    tint = Color.White.copy(alpha = if (canMoveUp) 0.9f else 0.25f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            SmallActionCircle(
                                enabled = canMoveDown,
                                onClick = onMoveDown,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Move down",
                                    tint = Color.White.copy(alpha = if (canMoveDown) 0.9f else 0.25f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        if (!entry.isBuiltIn) {
                            SmallActionCircle(
                                background = RemoveBg,
                                onClick = onRemove,
                            ) {
                                Icon(
                                    painter = painterResource(SettingsR.drawable.mochy10_delete),
                                    contentDescription = "Remove",
                                    tint = RemoveTint,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallActionCircle(
    onClick: () -> Unit,
    enabled: Boolean = true,
    background: Color = Color(0xFF232327),
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
internal fun AddSlotCard(
    text: String,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .mochyPressBounce(interaction, pressedScale = 0.975f)
            .clip(RoundedCornerShape(24.dp))
            .background(HubTileColor)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = if (compact) 14.dp else 22.dp),
    ) {
        if (compact) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlusSquare(size = 38.dp)
                Spacer(Modifier.width(14.dp))
                Text(
                    text = text,
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.88f),
                )
            }
        } else {
            Text(
                text = text,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 18.sp,
                letterSpacing = (-0.3).sp,
                color = Color.White.copy(alpha = 0.88f),
            )
            Spacer(Modifier.height(14.dp))
            PlusSquare(size = 48.dp)
        }
    }
}

@Composable
private fun PlusSquare(size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Color(0xFF28282D)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(SettingsR.drawable.mochy10_add),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(size * 0.46f),
        )
    }
}

@Composable
internal fun RemoveModuleDialog(
    name: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1C1C1E),
        shape = RoundedCornerShape(24.dp),
        titleContentColor = Color.White,
        textContentColor = Color.White.copy(alpha = 0.78f),
        title = {
            Text(
                text = "Remove $name?",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
        },
        text = {
            Text(
                text = "This removes the module and its saved files from Krypton Player.",
                fontFamily = JioHotstarFontFamily,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Cancel",
                    fontFamily = JioHotstarFontFamily,
                    color = Color.White.copy(alpha = 0.82f),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = "Remove",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = RemoveTint,
                )
            }
        },
    )
}
