package dev.roxy.kryptonplayer.settings.screens.modules

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.data.modules.KryptonCatalogModule
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCatalog
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCategory
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleEntry
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import java.util.Locale

private val SurfaceCard = Color(0xFF121214)
private val SurfaceRaised = Color(0xFF1D1D21)
private val SurfaceBorder = Color.White.copy(alpha = 0.08f)
private val TextMuted = Color(0xFF8E8E93)
private val TextSecondary = Color(0xFFB4B4BA)
private val InstalledGreen = Color(0xFF34C759)

private enum class CatalogInstallStatus {
    INSTALL,
    UPDATE,
    OPEN,
}

@Composable
fun ModuleBrowserScreen(
    onNavigateUp: () -> Unit,
    onModuleInstalled: (String) -> Unit,
    viewModel: ModulesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val keyboard = LocalSoftwareKeyboardController.current

    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val catalogState by viewModel.catalogState.collectAsStateWithLifecycle()
    val savedIds by viewModel.favouriteIds.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    var detailModule by remember { mutableStateOf<KryptonCatalogModule?>(null) }
    var showFindSheet by remember { mutableStateOf(false) }
    var pendingInstallUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshCatalog(force = false)
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.clearStatusMessage()
    }

    val snapshot = catalogState.snapshot
    val allModules = snapshot.modules
    val activeCategory = remember(selectedCategory) {
        selectedCategory?.let { KryptonModuleCategory.parse(it) }
    }

    val installedById = remember(entries) {
        entries.associateBy { it.id.lowercase(Locale.ROOT) }
    }
    val installedByRepo = remember(entries) {
        buildMap<String, KryptonModuleEntry> {
            entries.forEach { entry ->
                KryptonModuleCatalog.normalizeRepoKey(entry.sourceUrl)?.let { key ->
                    put(key, entry)
                }
            }
        }
    }

    fun matchInstalled(module: KryptonCatalogModule): KryptonModuleEntry? {
        installedById[module.id.lowercase(Locale.ROOT)]?.let { return it }
        module.builtInId?.lowercase(Locale.ROOT)?.let { installedById[it]?.let { matched -> return matched } }
        KryptonModuleCatalog.normalizeRepoKey(module.githubUrl)?.let { installedByRepo[it]?.let { matched -> return matched } }
        KryptonModuleCatalog.normalizeRepoKey(module.zipUrl)?.let { installedByRepo[it]?.let { matched -> return matched } }
        KryptonModuleCatalog.normalizeRepoKey(module.manifestUrl)?.let { installedByRepo[it]?.let { matched -> return matched } }
        return entries.firstOrNull {
            it.isBuiltIn &&
                it.category == module.category &&
                it.name.equals(module.name, ignoreCase = true)
        }
    }

    fun statusOf(module: KryptonCatalogModule): Pair<CatalogInstallStatus, KryptonModuleEntry?> {
        val installed = matchInstalled(module) ?: return CatalogInstallStatus.INSTALL to null
        val newerAvailable = !installed.isBuiltIn &&
            module.version.isNotBlank() &&
            installed.version.isNotBlank() &&
            compareSemver(module.version, installed.version) > 0
        return (if (newerAvailable) CatalogInstallStatus.UPDATE else CatalogInstallStatus.OPEN) to installed
    }

    val filteredModules = remember(allModules, query, activeCategory, savedOnly, savedIds) {
        KryptonModuleCatalog.matching(
            modules = allModules,
            query = query,
            selectedCategory = activeCategory,
            savedOnly = savedOnly,
            savedIds = savedIds,
        )
    }

    val isUrlSearch = remember(query) { KryptonModuleCatalog.isLikelyUrlQuery(query) }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    fun openExternal(url: String) {
        runCatching { uriHandler.openUri(url) }
            .onFailure { Toast.makeText(context, "Couldn't open link", Toast.LENGTH_SHORT).show() }
    }

    fun openImportUrl(url: String) {
        detailModule = null
        pendingInstallUrl = url
        showFindSheet = true
    }

    fun onModuleAction(module: KryptonCatalogModule) {
        val (status, installed) = statusOf(module)
        when (status) {
            CatalogInstallStatus.OPEN -> {
                detailModule = null
                installed?.let { onModuleInstalled(it.id) }
            }
            CatalogInstallStatus.INSTALL, CatalogInstallStatus.UPDATE -> {
                val url = module.preferredInstallUrl
                if (url != null) openImportUrl(url) else openExternal(module.telegramPostUrl)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        LazyColumn(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = statusTop + 12.dp,
                bottom = navBottom + 36.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Clean minimal header
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(SurfaceCard)
                            .border(1.dp, SurfaceBorder, CircleShape)
                            .clickable(onClick = onNavigateUp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(SettingsR.drawable.mochy10_arrow_back),
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    Text(
                        text = "Discover",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        letterSpacing = (-0.5).sp,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(SurfaceCard)
                            .border(1.dp, SurfaceBorder, CircleShape)
                            .clickable { viewModel.refreshCatalog(force = true) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (catalogState.isLoading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        } else {
                            Icon(
                                painter = painterResource(SettingsR.drawable.mochy10_refresh),
                                contentDescription = "Refresh",
                                tint = Color.White,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }

            // Single search bar
            item(key = "search") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchBar(
                        value = query,
                        onValueChange = { query = it },
                        onSearch = {
                            keyboard?.hide()
                            if (isUrlSearch) openImportUrl(query.trim())
                        },
                    )
                    if (isUrlSearch) {
                        UrlPreviewRow(
                            url = query.trim(),
                            onClick = {
                                keyboard?.hide()
                                openImportUrl(query.trim())
                            },
                        )
                    }
                }
            }

            // Single clean category filter row
            item(key = "filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterPill(
                        label = "All",
                        selected = activeCategory == null && !savedOnly,
                        onClick = {
                            selectedCategory = null
                            savedOnly = false
                        },
                    )
                    KryptonModuleCategory.entries.forEach { cat ->
                        FilterPill(
                            label = cat.displayName(),
                            selected = activeCategory == cat && !savedOnly,
                            onClick = {
                                savedOnly = false
                                selectedCategory = if (selectedCategory == cat.wire) null else cat.wire
                            },
                        )
                    }
                    if (savedIds.isNotEmpty()) {
                        FilterPill(
                            label = "Saved",
                            selected = savedOnly,
                            onClick = {
                                selectedCategory = null
                                savedOnly = !savedOnly
                            },
                        )
                    }
                }
            }

            // Subtle count / offline notice
            item(key = "meta") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val countLabel = if (filteredModules.size == 1) "1 module" else "${filteredModules.size} modules"
                    Text(
                        text = countLabel,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.sp,
                        color = TextMuted,
                    )
                    if (!catalogState.error.isNullOrBlank()) {
                        Text(
                            text = catalogState.error.orEmpty(),
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 11.sp,
                            color = TextMuted,
                        )
                    }
                }
            }

            // Module cards (each module shown exactly once)
            if (filteredModules.isEmpty()) {
                item(key = "empty") {
                    EmptyStateCard(
                        hasQuery = query.isNotBlank(),
                        onImportFile = {
                            pendingInstallUrl = if (isUrlSearch) query.trim() else null
                            showFindSheet = true
                        },
                        onOpenTopic = { openExternal(snapshot.telegramTopicUrl) },
                    )
                }
            } else {
                items(filteredModules, key = { it.id }) { module ->
                    val (status, installed) = statusOf(module)
                    ModuleCatalogCard(
                        module = module,
                        status = status,
                        installed = installed,
                        onOpenDetail = { detailModule = module },
                        onActionClick = { onModuleAction(module) },
                    )
                }
            }

            // Quiet footer links (no Telegram blue logo / loud banner)
            item(key = "footer") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Import file",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = TextMuted,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                pendingInstallUrl = null
                                showFindSheet = true
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    Text(
                        text = "·",
                        color = TextMuted,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "Module topic",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = TextMuted,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { openExternal(snapshot.telegramTopicUrl) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }

    detailModule?.let { module ->
        val (status, installed) = statusOf(module)
        ModuleDetailSheet(
            module = module,
            status = status,
            installed = installed,
            isSaved = module.id in savedIds,
            onToggleSaved = { viewModel.toggleFavourite(module.id) },
            onShare = { shareModule(context, "${module.name} — ${module.primaryShareUrl}") },
            onOpenGitHub = module.githubUrl?.let { url -> { openExternal(url) } },
            onOpenTopic = { openExternal(module.telegramPostUrl) },
            onPrimaryAction = { onModuleAction(module) },
            onDismiss = { detailModule = null },
        )
    }

    if (showFindSheet) {
        FindModulesSheet(
            viewModel = viewModel,
            initialUrl = pendingInstallUrl,
            onInitialUrlConsumed = { pendingInstallUrl = null },
            onDismiss = {
                pendingInstallUrl = null
                showFindSheet = false
            },
            onAdded = { moduleId ->
                pendingInstallUrl = null
                showFindSheet = false
                onModuleInstalled(moduleId)
            },
        )
    }
}

@Composable
private fun SearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, SurfaceBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(SettingsR.drawable.mochy10_search_outline),
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = "Search or paste link",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 14.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = Color.White,
                ),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(SurfaceRaised)
                    .clickable { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(SettingsR.drawable.mochy10_close),
                    contentDescription = "Clear",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
private fun UrlPreviewRow(
    url: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceRaised)
            .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painter = painterResource(SettingsR.drawable.mochy10_link),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(17.dp),
        )
        Text(
            text = url,
            fontFamily = JioHotstarFontFamily,
            fontSize = 12.sp,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "Preview",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = Color.Black,
            modifier = Modifier
                .clip(CircleShape)
                .background(Color.White)
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(if (selected) Color.White else SurfaceCard)
            .border(
                width = if (selected) 0.dp else 1.dp,
                color = if (selected) Color.Transparent else SurfaceBorder,
                shape = CircleShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = if (selected) Color.Black else TextSecondary,
        )
    }
}

@Composable
private fun ModuleCatalogCard(
    module: KryptonCatalogModule,
    status: CatalogInstallStatus,
    installed: KryptonModuleEntry?,
    onOpenDetail: () -> Unit,
    onActionClick: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceCard)
            .border(1.dp, SurfaceBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenDetail)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!module.bannerUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(module.bannerUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = module.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2.35f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceRaised),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(SurfaceRaised),
                contentAlignment = Alignment.Center,
            ) {
                if (!module.iconUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(module.iconUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painter = painterResource(categoryIcon(module.category)),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = module.name,
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val stateTag = when {
                    installed?.isBuiltIn == true && installed.enabled -> "Enabled"
                    installed?.isBuiltIn == true -> "Built-in"
                    installed != null && installed.enabled -> "Enabled"
                    installed != null -> "Installed"
                    else -> module.category.displayName()
                }
                Text(
                    text = "v${module.version} · $stateTag",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    color = if (installed?.enabled == true) InstalledGreen else TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            ModuleActionButton(
                status = status,
                onClick = onActionClick,
            )
        }

        if (module.description.isNotBlank()) {
            Text(
                text = module.description,
                fontFamily = JioHotstarFontFamily,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ModuleActionButton(
    status: CatalogInstallStatus,
    onClick: () -> Unit,
) {
    val label = when (status) {
        CatalogInstallStatus.INSTALL -> "Install"
        CatalogInstallStatus.UPDATE -> "Update"
        CatalogInstallStatus.OPEN -> "Open"
    }
    val isPrimary = status != CatalogInstallStatus.OPEN
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(34.dp)
                .widthIn(min = 74.dp)
                .clip(CircleShape)
                .background(if (isPrimary) Color.White else SurfaceRaised)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = if (isPrimary) Color.Black else Color.White,
            )
        }
    }
}

@Composable
private fun EmptyStateCard(
    hasQuery: Boolean,
    onImportFile: () -> Unit,
    onOpenTopic: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceCard)
            .border(1.dp, SurfaceBorder, RoundedCornerShape(18.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (hasQuery) "No modules match your search" else "No modules yet",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = Color.White,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onImportFile)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "Import file / link",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = Color.Black,
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(SurfaceRaised)
                    .clickable(onClick = onOpenTopic)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "Module topic",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun ModuleDetailSheet(
    module: KryptonCatalogModule,
    status: CatalogInstallStatus,
    installed: KryptonModuleEntry?,
    isSaved: Boolean,
    onToggleSaved: () -> Unit,
    onShare: () -> Unit,
    onOpenGitHub: (() -> Unit)?,
    onOpenTopic: () -> Unit,
    onPrimaryAction: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    MochiActionBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!module.bannerUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(module.bannerUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = module.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2.2f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceRaised),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(SurfaceRaised),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!module.iconUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(module.iconUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            painter = painterResource(categoryIcon(module.category)),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = module.name,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        color = Color.White,
                    )
                    val metaLine = buildString {
                        append("v${module.version} · ${module.author}")
                        if (installed?.isBuiltIn == true) append(" · Built-in")
                    }
                    Text(
                        text = metaLine,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.sp,
                        color = TextMuted,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(SurfaceRaised)
                        .clickable(onClick = onToggleSaved),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(SettingsR.drawable.mochy10_star),
                        contentDescription = "Save",
                        tint = if (isSaved) Color.White else TextMuted,
                        modifier = Modifier.size(17.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(SurfaceRaised)
                        .clickable(onClick = onShare),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(SettingsR.drawable.mochy10_share),
                        contentDescription = "Share",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceCard)
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MetaItem("Category", module.category.displayName())
                if (module.sizeBytes > 0L) {
                    MetaItem("Size", formatBytes(module.sizeBytes))
                }
                if (module.updatedAt.length >= 10) {
                    MetaItem("Updated", module.updatedAt.take(10))
                }
            }

            if (module.description.isNotBlank()) {
                Text(
                    text = module.description,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = TextSecondary,
                )
            }

            val ctaLabel = when (status) {
                CatalogInstallStatus.INSTALL -> "Install"
                CatalogInstallStatus.UPDATE -> "Update"
                CatalogInstallStatus.OPEN -> "Open"
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onPrimaryAction),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = ctaLabel,
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color.Black,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onOpenGitHub != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(CircleShape)
                            .background(SurfaceRaised)
                            .clickable(onClick = onOpenGitHub),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "GitHub",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = Color.White,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(CircleShape)
                        .background(SurfaceRaised)
                        .clickable(onClick = onOpenTopic),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Module topic",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetaItem(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontSize = 10.sp,
            color = TextMuted,
        )
        Text(
            text = value,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = Color.White,
        )
    }
}

private fun KryptonModuleCategory.displayName(): String = when (this) {
    KryptonModuleCategory.LOOKS -> "Looks"
    KryptonModuleCategory.SUBTITLES -> "Subtitles"
    KryptonModuleCategory.SOURCES -> "Sources"
    KryptonModuleCategory.TOOLS -> "Tools"
}

@DrawableRes
private fun categoryIcon(category: KryptonModuleCategory): Int = when (category) {
    KryptonModuleCategory.LOOKS -> SettingsR.drawable.mochy10_sparks
    KryptonModuleCategory.SUBTITLES -> SettingsR.drawable.mochy10_lyrics
    KryptonModuleCategory.SOURCES -> SettingsR.drawable.mochy10_network_node
    KryptonModuleCategory.TOOLS -> SettingsR.drawable.mochy10_puzzle
}

private fun compareSemver(a: String, b: String): Int {
    val cleanA = a.trim().removePrefix("v").removePrefix("V")
    val cleanB = b.trim().removePrefix("v").removePrefix("V")
    val coreA = cleanA.substringBefore('-').substringBefore('+')
    val coreB = cleanB.substringBefore('-').substringBefore('+')
    val pa = coreA.split('.').map { it.takeWhile(Char::isDigit).toLongOrNull() ?: 0L }
    val pb = coreB.split('.').map { it.takeWhile(Char::isDigit).toLongOrNull() ?: 0L }
    val max = maxOf(pa.size, pb.size)
    for (i in 0 until max) {
        val cmp = pa.getOrElse(i) { 0L }.compareTo(pb.getOrElse(i) { 0L })
        if (cmp != 0) return cmp
    }
    val preA = cleanA.substringAfter('-', "").substringBefore('+')
    val preB = cleanB.substringAfter('-', "").substringBefore('+')
    return when {
        preA.isEmpty() && preB.isNotEmpty() -> 1
        preA.isNotEmpty() && preB.isEmpty() -> -1
        else -> preA.compareTo(preB)
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

private fun shareModule(context: Context, text: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share"))
    }
}
