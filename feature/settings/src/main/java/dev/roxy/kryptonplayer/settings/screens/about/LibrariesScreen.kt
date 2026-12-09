package dev.roxy.kryptonplayer.settings.screens.about

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.util.withContext
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.bouncyPress

@Composable
fun LibrariesScreen(
    onNavigateUp: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = stringResource(id = R.string.libraries),
                onNavigateUp = onNavigateUp,
            )
        },
        containerColor = MochiSettingsColors.Canvas,
    ) { innerPadding ->
        val libs = remember { Libs.Builder().withContext(context).build() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(libs.libraries, key = { library -> library.uniqueId }) { library ->
                    val author = remember(library.uniqueId) {
                        library.developers.takeIf { it.isNotEmpty() }
                            ?.mapNotNull { it.name }
                            ?.joinToString(", ")
                            ?.takeIf { it.isNotBlank() }
                            ?: library.organization?.name
                            ?: ""
                    }
                    val licenseNames = remember(library.uniqueId) {
                        library.licenses.map { it.name }
                    }
                    LibraryItemCard(
                        name = library.name,
                        version = library.artifactVersion,
                        author = author,
                        licenseNames = licenseNames,
                        hasWebsite = !library.website.isNullOrBlank(),
                        onClick = {
                            library.website?.takeIf { it.isNotBlank() }?.let {
                                uriHandler.openUriOrToast(uri = it, context = context)
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * Cold matte obsidian card presenting a third-party open-source library entry and its licenses.
 */
@Composable
private fun LibraryItemCard(
    name: String,
    version: String?,
    author: String,
    licenseNames: List<String>,
    hasWebsite: Boolean,
    onClick: () -> Unit,
) {
    MochiSettingsCard(
        modifier = if (hasWebsite) Modifier.bouncyPress(scaleDown = 0.985f) else Modifier,
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 18.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = hasWebsite, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                version?.takeIf { it.isNotBlank() }?.let { artifactVersion ->
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = MochiSettingsColors.Row,
                        border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                    ) {
                        Text(
                            text = artifactVersion,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = MochiSettingsColors.TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (author.isNotBlank()) {
                Text(
                    text = author,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = MochiSettingsColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (licenseNames.isNotEmpty()) {
                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    licenseNames.forEach { licenseName ->
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = MochiSettingsColors.IconBadge,
                            border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                        ) {
                            Text(
                                text = licenseName,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = MochiSettingsColors.TextSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}
