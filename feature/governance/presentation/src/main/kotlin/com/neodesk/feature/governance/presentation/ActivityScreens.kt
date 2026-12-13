package com.neodesk.feature.governance.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.neodesk.core.designsystem.theme.Spacing
import com.neodesk.core.domain.gateway.AuditLog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ActivityViewModel @Inject constructor(audit: AuditLog) : ViewModel() {
    val entries = audit.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun ActivityScreen(onOpen: (String) -> Unit, viewModel: ActivityViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val filters = listOf("All", "Tools", "Masking events", "Errors")
    val row = rememberLazyListState()
    Column(Modifier.fillMaxSize()) {
        Text("Activity", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(Spacing.lg))
        LazyRow(state = row, contentPadding = PaddingValues(horizontal = Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            items(filters, key = { it }) { filter -> Text(filter, modifier = Modifier.padding(Spacing.sm)) }
        }
        if (entries.isEmpty()) {
            Text("Tool approvals, masking counts, and model routes appear here. Values that were masked are never stored.", modifier = Modifier.padding(Spacing.lg))
        }
        LazyColumn {
            items(entries, key = { it.id }) { entry ->
                TextButton(onClick = { onOpen(entry.id) }) {
                    Text("${entry.type.name} · ${entry.summary}")
                }
            }
        }
    }
}

@Composable
fun AuditEntryDetailScreen(auditId: String, viewModel: ActivityViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val entry = entries.firstOrNull { it.id == auditId }
    Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Text(entry?.summary ?: "Audit entry", style = MaterialTheme.typography.headlineMedium)
        Text(entry?.payloadJson.orEmpty())
        Text("Hash ${entry?.hash.orEmpty().take(16)}")
    }
}
