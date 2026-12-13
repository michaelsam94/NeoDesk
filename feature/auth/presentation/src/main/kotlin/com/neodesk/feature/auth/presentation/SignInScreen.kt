package com.neodesk.feature.auth.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.neodesk.core.designsystem.theme.Spacing
import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.gateway.ManagedConfigSource
import com.neodesk.core.domain.gateway.SessionRepository
import com.neodesk.feature.auth.domain.SignInWithSsoUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SignInViewModel @Inject constructor(
    private val signIn: SignInWithSsoUseCase,
    private val sessions: SessionRepository,
    config: ManagedConfigSource,
) : ViewModel() {
    val session = sessions.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val company = kotlinx.coroutines.flow.flow { emit(config.current().companyName) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")
    var error by mutableStateOf<String?>(null)
        private set

    fun signIn(onDone: () -> Unit) {
        viewModelScope.launch {
            error = null
            when (val start = signIn.start()) {
                is Outcome.Success -> if (start.value == "neodesk://debug-signin") {
                    signIn.complete(start.value)
                    onDone()
                } else {
                    error = "Corporate sign-in needs a browser session. Use Continue on this device when no gateway is assigned."
                }
                is Outcome.Failure -> error = "This device has no company gateway yet. NeoDesk can still answer from documents on the phone."
            }
        }
    }
}

@Composable
fun SignInScreen(onSignedIn: () -> Unit, viewModel: SignInViewModel = hiltViewModel()) {
    val company by viewModel.company.collectAsStateWithLifecycle()
    val local = company.isBlank() || company == "this device"
    Column(
        Modifier.fillMaxSize().padding(Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("NeoDesk", style = MaterialTheme.typography.headlineLarge)
        Text(
            if (local) {
                "No company gateway is assigned. Continue on this device and NeoDesk answers from your documents without sending the question to a server."
            } else {
                "Sign in with your corporate account for $company."
            },
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(onClick = { viewModel.signIn(onSignedIn) }) {
            Text(if (local) "Continue on this device" else "Continue with SSO")
        }
        viewModel.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun ManagedConfigErrorScreen() {
    Column(Modifier.fillMaxSize().padding(Spacing.xl), verticalArrangement = Arrangement.Center) {
        Text("This device is not managed", style = MaterialTheme.typography.headlineMedium)
        Text("Ask Group IT to assign NeoDesk in Managed Google Play and push the gateway configuration.")
    }
}

@Composable
fun DisclosureScreen(onContinue: (offlineOnly: Boolean) -> Unit) {
    Column(Modifier.fillMaxSize().padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
        Text("How NeoDesk handles your data", style = MaterialTheme.typography.headlineMedium)
        Text("Your questions, and relevant passages from your documents, are sent to your company's AI gateway after emails, IDs, card numbers and secrets are masked on this device. Documents marked Local only and offline answers never leave the phone. Actions like tickets always need your approval.")
        Button(onClick = { onContinue(false) }) { Text("Continue") }
        Button(onClick = { onContinue(true) }) { Text("Use offline only") }
    }
}
