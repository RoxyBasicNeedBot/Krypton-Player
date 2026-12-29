// Ported & adapted from Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
//   - ui/screens/settings/modules/FindModulesSheet.kt
//   - ui/screens/settings/modules/ScriptWarningSheet.kt (ModuleGoBackButton)
package dev.roxy.kryptonplayer.settings.screens.modules

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleImportResult
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import kotlinx.coroutines.launch

private val ZipPickerMimeTypes = arrayOf("application/zip", "application/octet-stream", "*/*")

private enum class AddModuleStep {
    HOME,
    BY_LINK,
}

@Composable
internal fun FindModulesSheet(
    viewModel: ModulesViewModel,
    onDismiss: () -> Unit,
    onAdded: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    var step by rememberSaveable { mutableStateOf(AddModuleStep.HOME) }
    var link by rememberSaveable { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun importZip(uri: Uri) {
        if (checking) return
        checking = true
        problem = null
        scope.launch {
            when (val result = viewModel.importFromUriResult(uri)) {
                is KryptonModuleImportResult.Success -> onAdded(result.entry.id)
                is KryptonModuleImportResult.Failure -> problem = result.reason
            }
            checking = false
        }
    }

    fun importLink() {
        val trimmed = link.trim()
        if (trimmed.isEmpty() || checking) return
        keyboard?.hide()
        checking = true
        problem = null
        scope.launch {
            when (val result = viewModel.importFromUrlResult(trimmed)) {
                is KryptonModuleImportResult.Success -> onAdded(result.entry.id)
                is KryptonModuleImportResult.Failure -> problem = result.reason
            }
            checking = false
        }
    }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) importZip(uri)
    }

    MochiActionBottomSheet(
        onDismissRequest = { if (!checking) onDismiss() },
    ) {
        BackHandler(enabled = step == AddModuleStep.BY_LINK && !checking) {
            problem = null
            step = AddModuleStep.HOME
        }

        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "findModulesStep",
        ) { current ->
            when (current) {
                AddModuleStep.HOME -> AddModuleHomeStep(
                    checking = checking,
                    problem = problem,
                    onPickZip = {
                        problem = null
                        zipPicker.launch(ZipPickerMimeTypes)
                    },
                    onAddByLink = {
                        problem = null
                        step = AddModuleStep.BY_LINK
                    },
                    onGoBack = { if (!checking) onDismiss() },
                )

                AddModuleStep.BY_LINK -> AddModuleByLinkStep(
                    link = link,
                    checking = checking,
                    problem = problem,
                    onLinkChange = {
                        link = it
                        problem = null
                    },
                    onSubmit = ::importLink,
                    onGoBack = {
                        if (!checking) {
                            problem = null
                            step = AddModuleStep.HOME
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun AddModuleHomeStep(
    checking: Boolean,
    problem: String?,
    onPickZip: () -> Unit,
    onAddByLink: () -> Unit,
    onGoBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
    ) {
        Text(
            text = "Add new module",
            color = Color.White,
            fontFamily = JioHotstarFontFamily,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.03).em,
        )
        Spacer(Modifier.height(18.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            AddSourceTile(
                iconRes = SettingsR.drawable.mochy10_folder,
                label = "Add zip\nmodule",
                enabled = !checking,
                onClick = onPickZip,
                modifier = Modifier.weight(1f),
            )
            AddSourceTile(
                iconRes = SettingsR.drawable.mochy10_link,
                label = "Add by link",
                iconRotation = 45f,
                enabled = !checking,
                onClick = onAddByLink,
                modifier = Modifier.weight(1f),
            )
        }

        if (checking) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 14.dp, start = 4.dp),
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Checking…",
                    color = Color.White.copy(alpha = 0.72f),
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 13.sp,
                )
            }
        }

        problem?.let { ProblemText(it) }

        Spacer(Modifier.height(24.dp))
        SheetGoBackButton(text = "go back", enabled = !checking, onClick = onGoBack)
    }
}

@Composable
private fun AddModuleByLinkStep(
    link: String,
    checking: Boolean,
    problem: String?,
    onLinkChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onGoBack: () -> Unit,
) {
    val canSubmit = link.isNotBlank() && !checking

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
    ) {
        Text(
            text = "Add new module",
            color = Color.White,
            fontFamily = JioHotstarFontFamily,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.03).em,
        )
        Spacer(Modifier.height(16.dp))

        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.22f))
                .padding(horizontal = 18.dp, vertical = 13.dp),
        ) {
            if (link.isEmpty()) {
                Text(
                    text = "https://… or a GitHub project",
                    color = Color.White.copy(alpha = 0.48f),
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 14.sp,
                )
            }
            BasicTextField(
                value = link,
                onValueChange = onLinkChange,
                textStyle = TextStyle(
                    color = Color.White,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 14.sp,
                ),
                cursorBrush = SolidColor(Color.White),
                singleLine = false,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(
                    onGo = { if (canSubmit) onSubmit() },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        problem?.let { ProblemText(it) }

        if (link.isNotBlank() || checking) {
            Spacer(Modifier.height(12.dp))
            SheetWhitePillButton(
                text = if (checking) "Checking…" else "Add module",
                enabled = canSubmit,
                onClick = onSubmit,
            )
        }

        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            NoteLine("• Only HTTPS links are allowed")
            NoteLine("• Zip packs only")
            NoteLine("• Only add modules from sources you trust")
        }

        Spacer(Modifier.height(24.dp))
        SheetGoBackButton(text = "go back", enabled = !checking, onClick = onGoBack)
    }
}

@Composable
private fun AddSourceTile(
    @DrawableRes iconRes: Int,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconRotation: Float = 0f,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(70.dp)
            .mochyPressBounce(interaction, pressedScale = 0.96f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF2B2B2F))
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(26.dp)
                .rotate(iconRotation),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = Color.White,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.5.sp,
            lineHeight = 17.sp,
        )
    }
}

@Composable
private fun NoteLine(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.78f),
        fontFamily = JioHotstarFontFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
}

@Composable
private fun ProblemText(text: String) {
    Text(
        text = text,
        color = RemoveTint,
        fontFamily = JioHotstarFontFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        modifier = Modifier.padding(top = 10.dp, start = 4.dp),
    )
}

@Composable
private fun SheetWhitePillButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .mochyPressBounce(interaction, pressedScale = 0.97f)
            .clip(CircleShape)
            .background(if (enabled) Color.White else Color.White.copy(alpha = 0.32f))
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Text(
            text = text,
            color = Color.Black,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.5.sp,
        )
    }
}

@Composable
internal fun SheetGoBackButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Text(
            text = text,
            color = Color.White.copy(alpha = if (enabled) 1f else 0.45f),
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
        )
    }
}
