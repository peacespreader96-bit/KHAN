package com.afrozkhan.khanai.ui.documents

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.afrozkhan.khanai.di.AppContainer
import com.afrozkhan.khanai.engine.RetrievedChunk
import kotlinx.coroutines.launch

@Composable
fun DocumentLibraryScreen(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val docs by container.database.documentDao().observeDocuments().collectAsState(initial = emptyList())
    var searchQuery by remember { mutableStateOf("") }
    var searchHits by remember { mutableStateOf<List<RetrievedChunk>>(emptyList()) }
    var status by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                status = "Indexing document..."
                container.documentIntelligence.importDocument(uri)
                    .onSuccess { status = "Indexed ${it.title} (${it.pageCount} pages, ${it.chunkCount} chunks)" }
                    .onFailure { status = it.message }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("PDF & File Intelligence", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Supports PDF, DOCX, TXT, CSV, JSON, Markdown, and source code with local RAG citations.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { picker.launch(arrayOf("*/*")) }) {
                Text("Import Document")
            }
        }

        status?.let { msg ->
            item {
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                    Text(msg, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search across indexed documents...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    scope.launch {
                        searchHits = container.documentIntelligence.queryLocalRag(searchQuery, emptyList())
                    }
                }) { Text("Search") }
            }
        }

        items(searchHits) { hit ->
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("${hit.documentTitle} — Page ${hit.pageNumber}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                    Text(hit.text.take(260), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            Text("Indexed Library (${docs.size})", style = MaterialTheme.typography.titleMedium)
        }

        items(docs, key = { it.id }) { doc ->
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(doc.title, fontWeight = FontWeight.Medium)
                        Text(
                            "${doc.pageCount} pages • ${doc.chunkCount} chunks • ${doc.fileSizeBytes / 1024} KB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { scope.launch { container.documentIntelligence.deleteDocument(doc) } }) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
