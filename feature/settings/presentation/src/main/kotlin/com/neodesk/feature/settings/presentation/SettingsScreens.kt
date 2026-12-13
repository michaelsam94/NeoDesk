package com.neodesk.feature.settings.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.neodesk.core.designsystem.theme.Spacing
import com.neodesk.core.domain.gateway.SessionRepository
import com.neodesk.core.domain.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(private val sessions: SessionRepository) : ViewModel() {
    val prefs = sessions.observe().map { sessions.preferences() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences(false, false, false, true, com.neodesk.core.domain.model.ThemePreference.SYSTEM, 0, "", false))

    fun setOfflineOnly(value: Boolean) {
        viewModelScope.launch { sessions.updatePreferences { it.copy(offlineOnly = value) } }
    }

    fun setDynamicColor(value: Boolean) {
        viewModelScope.launch { sessions.updatePreferences { it.copy(useDynamicColor = value) } }
    }

    fun acceptDisclosure(offlineOnly: Boolean) {
        viewModelScope.launch {
            sessions.updatePreferences { it.copy(disclosureAccepted = true, offlineOnly = offlineOnly) }
        }
    }
}

@Composable
fun SettingsScreen(
    onPrivacy: () -> Unit,
    onOfflineModel: () -> Unit,
    onDelete: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        Text("Use device colors")
        Switch(checked = prefs.useDynamicColor, onCheckedChange = viewModel::setDynamicColor)
        Text("Offline only")
        Switch(checked = prefs.offlineOnly, onCheckedChange = viewModel::setOfflineOnly)
        TextButton(onClick = onOfflineModel) { Text("Offline model") }
        TextButton(onClick = onPrivacy) { Text("Privacy") }
        TextButton(onClick = onDelete) { Text("Delete my data") }
        ModelRow()
    }
}

@Composable
private fun ModelRow() {
    val state = rememberLazyListState()
    val models = listOf("Cloud · GPT-class", "On-device · Gemma", "Offline · Extractive")
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        items(models, key = { it }) { model ->
            Text(model, modifier = Modifier.padding(Spacing.md).then(Modifier), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun PrivacyScreen() {
    Text(
        "Your prompts and the document passages used to answer them are sent to your company's AI gateway after sensitive data is masked on your device. Documents marked Local only never leave this device.",
        modifier = Modifier.padding(Spacing.lg),
    )
}

@Composable
fun OfflineModelScreen() {
    Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Text("Offline model", style = MaterialTheme.typography.headlineMedium)
        Text("A Gemma-class int4 model downloads only on unmetered Wi-Fi when storage and battery allow. SHA-256 is checked before the model loads. If it is missing, NeoDesk answers with cited passages only.")
    }
}

@Composable
fun DeleteMyDataScreen(onWipe: () -> Unit) {
    Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Text("Delete my data", style = MaterialTheme.typography.headlineMedium)
        Text("This removes local conversations, documents, the offline model, and signs you out. Audit entries already uploaded may be kept for the retention period your company configured.")
        TextButton(onClick = onWipe) { Text("Delete local data") }
    }
}

@Composable
fun AboutScreen() {
    Text("NeoDesk 1.0.0", modifier = Modifier.padding(24.dp))
}
