// Ported & adapted from Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
//   - ui/screens/settings/modules/FindModulesSheet.kt
//   - ui/screens/settings/modules/ScriptWarningSheet.kt (ModuleGoBackButton)
package dev.roxy.kryptonplayer.settings.screens.modules

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import dev.roxy.kryptonplayer.core.ui.components.launchSafely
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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCheckResult
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleImportResult
import dev.roxy.kryptonplayer.core.data.modules.KryptonModulePreview
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import java.io.File
import kotlinx.coroutines.launch

// Broad archive + JSON MIME list so Android pickers show .zip / .kryptonmodule.zip / manifest.json
// downloaded from Telegram, WhatsApp, Discord, or browsers (often labeled application/octet-stream).
private val ArchivePickerMimeTypes = arrayOf(
    "application/zip",
    "application/x-zip-compressed",
    "application/x-zip",
    "multipart/x-zip",
    "application/x-compressed",
    "application/java-archive",
    "application/octet-stream",
    "application/json",
    "text/json",
    "text/plain",
)

private class ModuleDocumentContract : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, input)
        }
}

private enum class AddModuleStep {
    HOME,
    BY_LINK,
    PREVIEW,
}

@Composable
internal fun FindModulesSheet(
    viewModel: ModulesViewModel,
    onDismiss: () -> Unit,
    onAdded: (String) -> Unit,
    initialUri: Uri? = null,
    onInitialUriConsumed: () -> Unit = {},
    initialUrl: String? = null,
    onInitialUrlConsumed: () -> Unit = {},
    onOpenStore: (() -> Unit)? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    var step by rememberSaveable { mutableStateOf(AddModuleStep.HOME) }
    var previousStep by rememberSaveable { mutableStateOf(AddModuleStep.HOME) }
    var link by rememberSaveable { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<KryptonModulePreview?>(null) }
    var enableOnAdd by rememberSaveable { mutableStateOf(true) }
    var committed by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            if (!committed) {
                preview?.stagingId?.let(viewModel::cancelPendingImport)
            }
        }
    }

    // Recover gracefully if configuration change recreated `step=PREVIEW` without an in-memory staged preview.
    LaunchedEffect(step, preview) {
        if (step == AddModuleStep.PREVIEW && preview == null) {
            step = previousStep
        }
    }

    fun clearPreview() {
        preview?.stagingId?.let(viewModel::cancelPendingImport)
        preview = null
    }

    fun checkZip(uri: Uri) {
        if (checking) return
        checking = true
        problem = null
        scope.launch {
            when (val result = viewModel.checkFromUriResult(uri)) {
                is KryptonModuleCheckResult.Ready -> {
                    clearPreview()
                    previousStep = AddModuleStep.HOME
                    preview = result.preview
                    step = AddModuleStep.PREVIEW
                }
                is KryptonModuleCheckResult.Failure -> problem = result.reason
            }
            checking = false
        }
    }

    fun checkLink(overrideUrl: String? = null) {
        val trimmed = (overrideUrl ?: link).trim()
        if (trimmed.isEmpty() || checking) return
        keyboard?.hide()
        checking = true
        problem = null
        scope.launch {
            when (val result = viewModel.checkFromUrlResult(trimmed)) {
                is KryptonModuleCheckResult.Ready -> {
                    clearPreview()
                    previousStep = AddModuleStep.BY_LINK
                    preview = result.preview
                    step = AddModuleStep.PREVIEW
                }
                is KryptonModuleCheckResult.Failure -> problem = result.reason
            }
            checking = false
        }
    }

    fun installPreview() {
        val current = preview ?: return
        if (checking) return
        checking = true
        problem = null
        scope.launch {
            when (val result = viewModel.commitPendingImport(current.stagingId, enableAfterAdd = enableOnAdd)) {
                is KryptonModuleImportResult.Success -> {
                    committed = true
                    preview = null
                    onAdded(result.entry.id)
                }
                is KryptonModuleImportResult.Failure -> problem = result.reason
            }
            checking = false
        }
    }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ModuleDocumentContract(),
    ) { uri ->
        if (uri != null) checkZip(uri)
    }

    // Separate ACTION_GET_CONTENT launcher lets users browse via Samsung My Files, ZArchiver, Solid Explorer, etc.
    val allFilesPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) checkZip(uri)
    }

    LaunchedEffect(initialUri, checking) {
        val uri = initialUri ?: return@LaunchedEffect
        if (checking) return@LaunchedEffect
        onInitialUriConsumed()
        checkZip(uri)
    }

    LaunchedEffect(initialUrl, checking) {
        val url = initialUrl?.trim().takeUnless { it.isNullOrEmpty() } ?: return@LaunchedEffect
        if (checking) return@LaunchedEffect
        link = url
        step = AddModuleStep.BY_LINK
        onInitialUrlConsumed()
        checkLink(url)
    }

    MochiActionBottomSheet(
        onDismissRequest = {
            if (!checking) {
                clearPreview()
                onDismiss()
            }
        },
    ) {
        BackHandler(enabled = step != AddModuleStep.HOME && !checking) {
            problem = null
            if (step == AddModuleStep.PREVIEW) {
                clearPreview()
                step = previousStep
            } else {
                step = AddModuleStep.HOME
            }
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
                        zipPicker.launchSafely(context, ArchivePickerMimeTypes)
                    },
                    onBrowseAllFiles = {
                        problem = null
                        allFilesPicker.launchSafely(context, "*/*")
                    },
                    onAddByLink = {
                        problem = null
                        step = AddModuleStep.BY_LINK
                    },
                    onOpenStore = onOpenStore?.let { openStore ->
                        {
                            clearPreview()
                            onDismiss()
                            openStore()
                        }
                    },
                    onGoBack = {
                        if (!checking) {
                            clearPreview()
                            onDismiss()
                        }
                    },
                )

                AddModuleStep.BY_LINK -> AddModuleByLinkStep(
                    link = link,
                    checking = checking,
                    problem = problem,
                    onLinkChange = {
                        link = it
                        problem = null
                    },
                    onSubmit = ::checkLink,
                    onGoBack = {
                        if (!checking) {
                            problem = null
                            step = AddModuleStep.HOME
                        }
                    },
                )

                AddModuleStep.PREVIEW -> {
                    val activePreview = preview
                    if (activePreview != null) {
                        AddModulePreviewStep(
                            preview = activePreview,
                            enableOnAdd = enableOnAdd,
                            checking = checking,
                            problem = problem,
                            onEnableChange = { enableOnAdd = it },
                            onConfirm = ::installPreview,
                            onGoBack = {
                                if (!checking) {
                                    problem = null
                                    clearPreview()
                                    step = previousStep
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddModuleHomeStep(
    checking: Boolean,
    problem: String?,
    onPickZip: () -> Unit,
    onBrowseAllFiles: () -> Unit,
    onAddByLink: () -> Unit,
    onOpenStore: (() -> Unit)?,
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
                label = "Add zip /\nmanifest",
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

        Text(
            text = "Can't see a custom module file? Browse all files",
            color = Color.White.copy(alpha = 0.62f),
            fontFamily = JioHotstarFontFamily,
            fontSize = 12.sp,
            modifier = Modifier
                .padding(top = 12.dp, start = 4.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = !checking, onClick = onBrowseAllFiles)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )

        if (onOpenStore != null) {
            Text(
                text = "or",
                color = Color.White.copy(alpha = 0.42f),
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = 10.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF2B2B2F))
                    .clickable(enabled = !checking, onClick = onOpenStore)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF2AABEE).copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(SettingsR.drawable.mochy10_search_outline),
                        contentDescription = null,
                        tint = Color(0xFF2AABEE),
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Module Store",
                        color = Color.White,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    Text(
                        text = "Trending, search & Telegram Topic #713",
                        color = Color.White.copy(alpha = 0.6f),
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    painter = painterResource(SettingsR.drawable.mochy10_chevron_right),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(18.dp),
                )
            }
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
                    text = "Checking module…",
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
            text = "Add by link",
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
                    text = "github.com/owner/repo, .zip, or manifest.json",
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
                text = if (checking) "Checking…" else "Check link",
                enabled = canSubmit,
                onClick = onSubmit,
            )
        }

        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            NoteLine("• Supports GitHub, GitLab, Codeberg, releases, .zip & manifest.json")
            NoteLine("• Also accepts direct HTTPS web module base links")
            NoteLine("• Zero code runs — only themes, fonts, shaders & options")
        }

        Spacer(Modifier.height(24.dp))
        SheetGoBackButton(text = "go back", enabled = !checking, onClick = onGoBack)
    }
}

@Composable
private fun AddModulePreviewStep(
    preview: KryptonModulePreview,
    enableOnAdd: Boolean,
    checking: Boolean,
    problem: String?,
    onEnableChange: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onGoBack: () -> Unit,
) {
    val context = LocalContext.current
    val iconFile = remember(preview.iconPath) {
        preview.iconPath?.let { File(it).takeIf { f -> f.isFile } }
    }
    val accent = remember(preview.accentHex, preview.category) {
        parseModuleHexColor(preview.accentHex) ?: categoryTint(preview.category)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
    ) {
        Text(
            text = if (preview.isUpdate) "Update module?" else "Add this module?",
            color = Color.White,
            fontFamily = JioHotstarFontFamily,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.03).em,
        )
        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1F1F24))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2B2B32)),
                contentAlignment = Alignment.Center,
            ) {
                if (iconFile != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(iconFile)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painter = painterResource(categoryIconRes(preview.category)),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = preview.name,
                    color = Color.White,
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append("v${preview.version}")
                        if (preview.author.isNotBlank()) append(" · ${preview.author}")
                    },
                    color = Color.White.copy(alpha = 0.68f),
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = preview.sourceLabel,
                    color = ModuleMutedText,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (preview.description.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = preview.description,
                color = Color.White.copy(alpha = 0.82f),
                fontFamily = JioHotstarFontFamily,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.height(10.dp))
        ModuleFlairRow(
            flairs = buildList {
                add(preview.category.label)
                if (preview.settingsCount > 0) add("${preview.settingsCount} options")
                if (preview.shaderCount > 0) add("${preview.shaderCount} shaders")
                addAll(preview.flairs)
            }.distinct().take(4),
            small = true,
            wrap = true,
        )

        if (preview.warnings.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            preview.warnings.take(6).forEach { warn ->
                Text(
                    text = "• $warn",
                    color = Color(0xFFFFD54F),
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
            if (preview.warnings.size > 6) {
                Text(
                    text = "+${preview.warnings.size - 6} more warning(s)",
                    color = Color(0xFFFFD54F).copy(alpha = 0.8f),
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 11.5.sp,
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .clickable(enabled = !checking) { onEnableChange(!enableOnAdd) }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Enable right after adding",
                color = Color.White,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f),
            )
            MochiSwitch(
                checked = enableOnAdd,
                onCheckedChange = onEnableChange,
                enabled = !checking,
                onTrackColor = StatusOn,
            )
        }

        problem?.let { ProblemText(it) }

        Spacer(Modifier.height(16.dp))
        SheetWhitePillButton(
            text = when {
                checking -> "Installing…"
                preview.isUpdate -> "Update ${preview.name}"
                else -> "Add ${preview.name}"
            },
            enabled = !checking,
            onClick = onConfirm,
        )
        Spacer(Modifier.height(10.dp))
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
