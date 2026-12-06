package com.example.dsatracker.ui.screens.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.ui.components.DsaCard
import com.example.dsatracker.ui.components.EmptyStatePanel
import com.example.dsatracker.ui.components.KeyValueRow

@Composable
fun ProgressPlaceholderScreen(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("progress_screen"),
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
                        text = stringResource(R.string.progress_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.progress_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "empty_state") {
                EmptyStatePanel(
                    icon = Icons.Outlined.Insights,
                    title = stringResource(R.string.progress_empty_title),
                    body = stringResource(R.string.progress_empty_body),
                    badgeText = stringResource(R.string.dashboard_status_not_initialized),
                )
            }

            item(key = "status_summary") {
                DsaCard(contentPadding = 16.dp) {
                    KeyValueRow(
                        label = stringResource(R.string.progress_state_label),
                        value = stringResource(R.string.progress_state_value),
                        showDivider = true,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.status_storage_label),
                        value = stringResource(R.string.status_storage_value),
                        showDivider = false,
                    )
                }
            }
        }
    }
}
