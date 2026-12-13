package com.neodesk.feature.agent.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.neodesk.core.designsystem.theme.Spacing
import com.neodesk.core.domain.gateway.ToolCallRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class OutboxViewModel @Inject constructor(tools: ToolCallRepository) : ViewModel() {
    val items = tools.observeOutbox().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun OutboxScreen(viewModel: OutboxViewModel = hiltViewModel()) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    Column(Modifier.padding(Spacing.lg)) {
        Text("Outbox")
        if (items.isEmpty()) Text("Confirmed actions that were queued offline show up here and run after you reconnect. Unconfirmed actions never run.")
        items.forEach { item -> Text("${item.summary} · ${item.status.name}") }
    }
}
