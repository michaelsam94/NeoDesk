package com.neodesk.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.neodesk.core.designsystem.theme.AssistantBubbleShape
import com.neodesk.core.designsystem.theme.Brand400
import com.neodesk.core.designsystem.theme.Guard400
import com.neodesk.core.designsystem.theme.Guard50
import com.neodesk.core.designsystem.theme.Neutral900
import com.neodesk.core.designsystem.theme.Spacing
import com.neodesk.core.designsystem.theme.UserBubbleShape
import com.neodesk.core.domain.error.AppError
import com.neodesk.core.domain.gateway.ChatRepository
import com.neodesk.core.domain.gateway.ConnectivityMonitor
import com.neodesk.core.domain.gateway.ManagedConfigSource
import com.neodesk.core.domain.gateway.PromptGuardrail
import com.neodesk.core.domain.gateway.SessionRepository
import com.neodesk.core.domain.gateway.ToolCallRepository
import com.neodesk.core.domain.gateway.ToolConfirmation
import com.neodesk.core.domain.model.GuardrailResult
import com.neodesk.core.domain.model.Message
import com.neodesk.core.domain.model.MessageRole
import com.neodesk.core.domain.model.MessageStatus
import com.neodesk.core.domain.model.PiiPolicy
import com.neodesk.core.domain.model.ToolCallRecord
import com.neodesk.feature.chat.domain.SendMessageUseCase
import com.neodesk.feature.chat.domain.StopGenerationUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class ChatSnapshot(
    val id: String?,
    val conversations: List<com.neodesk.core.domain.model.Conversation>,
    val messages: List<Message>,
    val text: String,
)

data class ChatUiState(
    val conversationId: String? = null,
    val conversations: ImmutableList<com.neodesk.core.domain.model.Conversation> = persistentListOf(),
    val messages: ImmutableList<Message> = persistentListOf(),
    val draft: String = "",
    val guardrail: String? = null,
    val streaming: Boolean = false,
    val routeLabel: String = "Offline · Extractive",
    val pendingTool: ToolCallRecord? = null,
    val error: String? = null,
    val online: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val send: SendMessageUseCase,
    private val stop: StopGenerationUseCase,
    private val chat: ChatRepository,
    private val guardrail: PromptGuardrail,
    private val configSource: ManagedConfigSource,
    private val connectivity: ConnectivityMonitor,
    private val session: SessionRepository,
    private val tools: ToolCallRepository,
    private val confirmation: ToolConfirmation,
) : ViewModel() {
    private val conversationId = MutableStateFlow<String?>(null)
    private val draft = MutableStateFlow("")
    private val error = MutableStateFlow<String?>(null)
    private val started = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val startedIds = started.asSharedFlow()

    val state = combine(
        combine(
            conversationId,
            chat.observeConversations(),
            conversationId.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else chat.observeMessages(id) },
            draft.debounce(250),
        ) { id, conversations, messages, text ->
            ChatSnapshot(id, conversations, messages, text)
        },
        connectivity.observe(),
        error,
    ) { snapshot, online, err ->
        val id = snapshot.id
        val conversations = snapshot.conversations
        val messages = snapshot.messages
        val text = snapshot.text
        val config = configSource.current()
        val prefs = session.preferences()
        val policy = PiiPolicy(config.piiPolicyLevel, config.nationalIdFormats, config.internalDomains, config.maskInternalHosts, config.allowUnmask)
        val banner = if (text.isBlank()) null else when (val scan = guardrail.scan(text, policy)) {
            is GuardrailResult.Masked -> {
                val kinds = scan.manifest.entries.map { it.kind.name.lowercase() }.distinct().joinToString(", ")
                "${scan.manifest.entries.size} items will be masked before sending: $kinds."
            }
            is GuardrailResult.Block -> "This message contains a private key and can't be sent."
            GuardrailResult.Allow -> null
        }
        val streaming = messages.any { it.status == MessageStatus.STREAMING }
        val route = messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.routeReason
        ChatUiState(
            conversationId = id,
            conversations = conversations.toImmutableList(),
            messages = messages.toImmutableList(),
            draft = draft.value,
            guardrail = banner,
            streaming = streaming,
            routeLabel = route ?: if (online && !prefs.offlineOnly) "Cloud · GPT-class" else "Offline · Extractive",
            error = err,
            online = online,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    fun open(id: String?) { conversationId.value = id }

    fun updateDraft(value: String) { draft.value = value }

    fun send() {
        val text = draft.value
        viewModelScope.launch {
            when (val result = send(com.neodesk.feature.chat.domain.SendCommand(conversationId.value, text, null))) {
                is com.neodesk.core.domain.error.Outcome.Success -> {
                    conversationId.value = result.value
                    draft.value = ""
                    error.value = null
                    started.tryEmit(result.value)
                }
                is com.neodesk.core.domain.error.Outcome.Failure -> error.value = render(result.error)
            }
        }
    }

    fun stopGenerating() { conversationId.value?.let(stop::invoke) }

    fun confirmTool(id: String, args: String, biometric: Boolean) {
        viewModelScope.launch { confirmation.confirm(id, args, biometric) }
    }

    fun rejectTool(id: String) { viewModelScope.launch { confirmation.reject(id) } }

    private fun render(error: AppError): String = when (error) {
        AppError.Offline -> "You're offline. Answering from your documents only."
        is AppError.GuardrailBlocked -> "This message contains a private key and can't be sent."
        is AppError.ToolRejectedByPolicy -> "That action isn't allowed by policy."
        is AppError.RateLimited -> "The gateway is busy. Try again shortly."
        AppError.Unauthorized -> "Your session expired. Sign in again."
        else -> "Something went wrong. The partial answer was kept."
    }
}

@Composable
fun ConversationListScreen(
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LazyColumn(contentPadding = PaddingValues(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        item {
            Text("Conversations", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Button(onClick = onNew) { Text("New conversation") }
        }
        if (state.conversations.isEmpty()) {
            item {
                Text("No conversations yet. Start one and ask a question. Until a company gateway is assigned, NeoDesk answers on this device.")
            }
        }
        items(state.conversations, key = { it.id }) { conversation ->
            TextButton(onClick = { onOpen(conversation.id) }, modifier = Modifier.fillMaxWidth()) {
                Text(conversation.title.ifBlank { "Untitled" }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun ChatThreadScreen(
    conversationId: String?,
    onStarted: (String) -> Unit = {},
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(conversationId) {
        if (conversationId != null && conversationId != "new") viewModel.open(conversationId)
    }
    LaunchedEffect(viewModel) {
        viewModel.startedIds.collect { id ->
            if (conversationId == "new") onStarted(id)
        }
    }
    var draft by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .widthIn(max = 760.dp)
            .padding(horizontal = Spacing.lg),
    ) {
        Text(state.routeLabel, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(vertical = Spacing.sm))
        val listState = rememberLazyListState()
        LazyColumn(
            modifier = Modifier.weight(1f),
            state = listState,
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            contentPadding = PaddingValues(vertical = Spacing.md),
        ) {
            items(state.messages.asReversed(), key = { it.id }, contentType = { it.role }) { message ->
                MessageBubble(message)
            }
        }
        val live = if (state.streaming) "Assistant is responding" else "Response complete"
        Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = live })
        state.guardrail?.let { banner ->
            Text(
                banner,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Guard50).border(1.dp, Guard400, RoundedCornerShape(8.dp)).padding(Spacing.md),
                color = Neutral900,
            )
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = Spacing.md)) {
            TextField(
                value = draft,
                onValueChange = {
                    draft = it
                    viewModel.updateDraft(it)
                },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask NeoDesk") },
                shape = MaterialTheme.shapes.extraLarge,
                colors = TextFieldDefaults.colors(
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    cursorColor = MaterialTheme.colorScheme.primary,
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
            )
            TextButton(
                onClick = {
                    if (state.streaming) viewModel.stopGenerating() else {
                        viewModel.send()
                        draft = ""
                    }
                },
                modifier = Modifier.padding(start = Spacing.sm).semantics {
                    contentDescription = if (state.streaming) "Stop generating" else "Send message"
                },
            ) {
                Icon(if (state.streaming) Icons.Outlined.Close else Icons.Outlined.Add, contentDescription = null, tint = Brand400)
            }
        }
    }
}

@Composable
private fun MessageBubble(message: Message) {
    val user = message.role == MessageRole.USER
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.xs),
        horizontalAlignment = if (user) Alignment.End else Alignment.Start,
    ) {
        val container = if (user) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
        val content = if (user) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        Column(
            modifier = Modifier
                .clip(if (user) UserBubbleShape else AssistantBubbleShape)
                .background(container)
                .border(if (user) 0.dp else 1.dp, MaterialTheme.colorScheme.outline, if (user) UserBubbleShape else AssistantBubbleShape)
                .padding(Spacing.md),
        ) {
            if (!user) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Person, contentDescription = "Assistant", tint = content)
                    Text(" NeoDesk", style = MaterialTheme.typography.labelSmall, color = content)
                }
            }
            if (user) Text(message.contentLocal, style = MaterialTheme.typography.bodyLarge, color = content)
            else Markdown(
                message.contentLocal.ifBlank { "…" },
                colors = markdownColor(text = content),
                modifier = Modifier.heightIn(min = 24.dp),
            )
            if (message.citations.isNotEmpty()) {
                val rowState = rememberLazyListState()
                LazyRow(
                    state = rowState,
                    contentPadding = PaddingValues(horizontal = Spacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    items(message.citations, key = { it.chunkId }) { citation ->
                        Text(
                            "${citation.documentTitle} p. ${citation.page}",
                            modifier = Modifier.widthIn(max = 220.dp).border(1.dp, Brand400, RoundedCornerShape(8.dp)).padding(Spacing.sm)
                                .semantics { contentDescription = "Open source: ${citation.documentTitle} p. ${citation.page}" },
                            color = content,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
