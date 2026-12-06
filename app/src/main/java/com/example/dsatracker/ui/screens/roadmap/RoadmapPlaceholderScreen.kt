package com.example.dsatracker.ui.screens.roadmap

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.ui.components.DsaCard
import com.example.dsatracker.ui.components.EmptyStatePanel
import com.example.dsatracker.ui.components.SectionHeader

@Composable
fun RoadmapPlaceholderScreen(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("roadmap_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "header") {
                Column {
                    Text(
                        text = stringResource(R.string.roadmap_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.roadmap_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "empty_state") {
                EmptyStatePanel(
                    icon = Icons.AutoMirrored.Outlined.ListAlt,
                    title = stringResource(R.string.roadmap_empty_title),
                    body = stringResource(R.string.roadmap_empty_body),
                    badgeText = stringResource(R.string.dashboard_status_not_initialized),
                )
            }

            item(key = "architecture_header") {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader(title = stringResource(R.string.roadmap_spec_header))
            }

            item(key = "architecture_specs") {
                DsaCard(contentPadding = 16.dp) {
                    ArchitectureSpecRow(
                        icon = Icons.Outlined.Lock,
                        title = stringResource(R.string.roadmap_spec_read_only_title),
                        description = stringResource(R.string.roadmap_spec_read_only_desc),
                        showDivider = true,
                    )
                    ArchitectureSpecRow(
                        icon = Icons.Outlined.Shield,
                        title = stringResource(R.string.roadmap_spec_isolated_title),
                        description = stringResource(R.string.roadmap_spec_isolated_desc),
                        showDivider = true,
                    )
                    ArchitectureSpecRow(
                        icon = Icons.Outlined.OfflinePin,
                        title = stringResource(R.string.roadmap_spec_offline_title),
                        description = stringResource(R.string.roadmap_spec_offline_desc),
                        showDivider = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun ArchitectureSpecRow(
    icon: ImageVector,
    title: String,
    description: String,
    showDivider: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}
