package com.neodesk.feature.knowledge.presentation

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
import com.neodesk.core.domain.gateway.DocumentRepository
import com.neodesk.core.domain.model.Collection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class KnowledgeViewModel @Inject constructor(documents: DocumentRepository) : ViewModel() {
    val docs = documents.observeDocuments().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val collections = documents.observeCollections().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun KnowledgeScreen(onOpen: (String) -> Unit, viewModel: KnowledgeViewModel = hiltViewModel()) {
    val docs by viewModel.docs.collectAsStateWithLifecycle()
    val collections by viewModel.collections.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(Spacing.lg)) {
        Text("Knowledge", style = MaterialTheme.typography.headlineMedium)
        CollectionRow(collections)
        if (docs.isEmpty()) {
            Text("No documents yet. Upload a PDF, DOCX, or text file. Scanning uses the system document scanner and does not need camera permission.", modifier = Modifier.padding(top = Spacing.xl))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            items(docs, key = { it.id }) { doc ->
                TextButton(onClick = { onOpen(doc.id) }) { Text("${doc.title} · ${doc.status.name}") }
            }
        }
    }
}

@Composable
private fun CollectionRow(collections: List<Collection>) {
    val state = rememberLazyListState()
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        items(collections, key = { it.id }) { collection ->
            Text(collection.name, modifier = Modifier.padding(Spacing.sm))
        }
    }
}

@Composable
fun DocumentDetailScreen(documentId: String) {
    Text("Document $documentId", modifier = Modifier.padding(Spacing.lg), style = MaterialTheme.typography.titleLarge)
}

@Composable
fun DocumentViewerScreen(documentId: String, chunkId: String?) {
    Text("Viewer $documentId chunk $chunkId", modifier = Modifier.padding(Spacing.lg))
}

@Composable
fun IngestionProgressScreen(batchId: String) {
    Text("Indexing batch $batchId", modifier = Modifier.padding(Spacing.lg))
}
