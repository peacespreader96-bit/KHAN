package com.afrozkhan.khanai.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.afrozkhan.khanai.data.local.AppPreferences
import com.afrozkhan.khanai.data.local.ChatMessageEntity
import com.afrozkhan.khanai.data.local.ChatSessionEntity
import com.afrozkhan.khanai.di.AppContainer
import com.afrozkhan.khanai.engine.EngineStatus
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    container: AppContainer,
    prefs: AppPreferences,
    isTablet: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chatDao = container.database.chatDao()
    val sessions by chatDao.observeSessions().collectAsState(initial = emptyList())
    val models by container.database.modelDao().observeModels().collectAsState(initial = emptyList())
    val docs by container.database.documentDao().observeDocuments().collectAsState(initial = emptyList())
    val engineStatus by container.inferenceEngine.status.collectAsState()
    val isListening by container.voiceEngine.isListening.collectAsState()

    var activeSessionId by remember { mutableStateOf<Long?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var inputText by remember { mutableStateOf("") }
    var streamingAnswer by remember { mutableStateOf("") }
    var streamingThinking by remember { mutableStateOf("") }
    var isStreaming by remember { mutableStateOf(false) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    val pendingImages = remember { mutableStateListOf<String>() }

    // Ensure at least one active session exists immediately on launch
    LaunchedEffect(sessions) {
        if (activeSessionId == null) {
            if (sessions.isNotEmpty()) {
                activeSessionId = sessions.first().id
            } else {
                activeSessionId = chatDao.insertSession(ChatSessionEntity(title = "New Conversation"))
            }
        }
    }

    val messages by (activeSessionId?.let { chatDao.observeMessages(it) }
        ?: kotlinx.coroutines.flow.flowOf(emptyList())).collectAsState(initial = emptyList())

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val check = container.visionManager.validateModelForVision(container.inferenceEngine.currentModel())
            if (!check.isSupported) {
                statusNotice = check.message
            } else {
                scope.launch {
                    container.visionManager.prepareImageAttachment(uri).onSuccess { file ->
                        pendingImages.add(file.absolutePath)
                        statusNotice = "Attached image (${file.name})"
                    }.onFailure {
                        statusNotice = it.message
                    }
                }
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            container.voiceEngine.startListening(
                onResult = { spoken -> inputText = if (inputText.isBlank()) spoken else "$inputText $spoken" },
                onError = { err -> statusNotice = err }
            )
        } else {
            statusNotice = "Microphone permission is required for voice input."
        }
    }

    fun sendUserPrompt(promptText: String) {
        val sessionId = activeSessionId ?: return
        val trimmed = promptText.trim()
        if (trimmed.isEmpty() || isStreaming) return

        scope.launch {
            statusNotice = null
            // Quick built-in tool hooks (/calc, /time)
            if (trimmed.startsWith("/calc ")) {
                val res = container.toolsEngine.calculatorTool(trimmed.removePrefix("/calc "))
                chatDao.insertMessage(ChatMessageEntity(sessionId = sessionId, role = "user", content = trimmed))
                chatDao.insertMessage(ChatMessageEntity(sessionId = sessionId, role = "assistant", content = res.outputText))
                return@launch
            }
            if (trimmed.equals("/time", ignoreCase = true)) {
                val res = container.toolsEngine.dateTimeTool()
                chatDao.insertMessage(ChatMessageEntity(sessionId = sessionId, role = "user", content = trimmed))
                chatDao.insertMessage(ChatMessageEntity(sessionId = sessionId, role = "assistant", content = res.outputText))
                return@launch
            }

            chatDao.insertMessage(
                ChatMessageEntity(
                    sessionId = sessionId,
                    role = "user",
                    content = trimmed,
                    imagePathsJoined = pendingImages.joinToString("|")
                )
            )
            pendingImages.clear()

            val currentSession = sessions.find { it.id == sessionId }
            if (currentSession != null && currentSession.title == "New Conversation") {
                chatDao.updateSession(
                    currentSession.copy(
                        title = trimmed.take(40),
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }

            val contextBlocks = mutableListOf<String>()
            val citations = mutableListOf<String>()

            // Local Document RAG retrieval
            if (docs.isNotEmpty()) {
                val ragHits = container.documentIntelligence.queryLocalRag(trimmed, emptyList())
                if (ragHits.isNotEmpty()) {
                    contextBlocks.add(
                        ragHits.joinToString("\n") { "[${it.documentTitle}, p.${it.pageNumber}]: ${it.text}" }
                    )
                    citations.addAll(ragHits.map { "${it.documentTitle} (p.${it.pageNumber})" }.distinct())
                }
            }

            // Optional Web Search tool
            if (prefs.webSearchEnabled) {
                val webRes = container.toolsEngine.webSearch(trimmed)
                contextBlocks.add(webRes.outputText)
                citations.addAll(webRes.citations)
            }

            val history = chatDao.getMessagesOnce(sessionId)
            isStreaming = true
            streamingAnswer = ""
            streamingThinking = ""

            val result = container.inferenceEngine.generateReply(
                history = history,
                systemPrompt = prefs.inference.systemPrompt,
                extraContextBlock = contextBlocks.joinToString("\n\n"),
                rawConfig = prefs.inference,
                onStreamUpdate = { thought, ans, _ ->
                    streamingThinking = thought
                    streamingAnswer = ans
                }
            )

            isStreaming = false
            result.onSuccess { metrics ->
                chatDao.insertMessage(
                    ChatMessageEntity(
                        sessionId = sessionId,
                        role = "assistant",
                        content = metrics.answerText.ifBlank { "(Stopped before output)" },
                        thinkingContent = metrics.thinkingText,
                        citationsJoined = citations.joinToString("|"),
                        tokenCount = metrics.tokenCount,
                        tokensPerSecond = metrics.tokensPerSec
                    )
                )
                if (prefs.ttsAutoSpeak && metrics.answerText.isNotBlank()) {
                    container.voiceEngine.speak(metrics.answerText)
                }
            }.onFailure { err ->
                statusNotice = err.message ?: "Inference failed. Load a GGUF model in Models tab."
            }
            streamingAnswer = ""
            streamingThinking = ""
        }
    }

    Row(modifier = Modifier.fillMaxSize()) {
        // Tablet Split-Pane Conversation Sidebar (Xiaomi Pad 6 optimization)
        if (isTablet) {
            Surface(
                modifier = Modifier.width(260.dp).fillMaxHeight(),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("KHAN AI", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        IconButton(onClick = {
                            scope.launch {
                                activeSessionId = chatDao.insertSession(ChatSessionEntity(title = "New Conversation"))
                            }
                        }) {
                            Icon(Icons.Outlined.Add, contentDescription = "New Chat")
                        }
                    }
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search chats...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val filtered = sessions.filter {
                            searchQuery.isBlank() || it.title.contains(searchQuery, ignoreCase = true)
                        }
                        items(filtered, key = { it.id }) { session ->
                            val selected = session.id == activeSessionId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.surfaceVariant
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .clickable { activeSessionId = session.id }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = session.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                IconButton(
                                    onClick = { scope.launch { chatDao.deleteSession(session) } },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.width(1.dp).fillMaxHeight())
        }

        // Main Chat Pane
        Column(modifier = Modifier.weight(1f).fillMaxSize()) {
            TopAppBar(
                title = {
                    Column {
                        Box {
                            val activeTitle = when (val st = engineStatus) {
                                is EngineStatus.Ready -> st.model.name
                                is EngineStatus.Generating -> "${st.model.name} (${"%.1f".format(st.tokensPerSec)} t/s)"
                                is EngineStatus.Loading -> "Loading ${st.modelName}..."
                                is EngineStatus.Error -> "Model Error"
                                EngineStatus.Idle -> "Select GGUF Model"
                            }
                            Text(
                                text = activeTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.clickable { modelMenuExpanded = true }
                            )
                            DropdownMenu(
                                expanded = modelMenuExpanded,
                                onDismissRequest = { modelMenuExpanded = false }
                            ) {
                                if (models.isEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("No GGUF models imported yet") },
                                        onClick = { modelMenuExpanded = false }
                                    )
                                } else {
                                    models.forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text("${m.name} (${m.quantType})") },
                                            onClick = {
                                                modelMenuExpanded = false
                                                scope.launch {
                                                    container.inferenceEngine.loadModel(m, prefs.inference)
                                                        .onFailure { statusNotice = it.message }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        val hw = remember { container.hardwareDetector.inspect() }
                        Text(
                            text = "${hw.availableRamMb} MB free • ${hw.thermalLevel.label} • ${prefs.inference.preset.title}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            activeSessionId = chatDao.insertSession(ChatSessionEntity(title = "New Conversation"))
                        }
                    }) {
                        Icon(Icons.Outlined.Add, contentDescription = "New Chat")
                    }
                    IconButton(onClick = {
                        val exportText = messages.joinToString("\n\n") {
                            "[${it.role.uppercase()}]\n${it.content}"
                        }
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, exportText)
                        }
                        context.startActivity(Intent.createChooser(share, "Export KHAN AI Chat"))
                    }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Export")
                    }
                }
            )

            statusNotice?.let { notice ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    MessageBubble(
                        message = msg,
                        onCopy = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("KHAN AI", msg.content))
                        },
                        onSpeak = { container.voiceEngine.speak(msg.content) },
                        onEditResend = if (msg.role == "user") {
                            {
                                inputText = msg.content
                                scope.launch {
                                    chatDao.deleteMessagesFrom(msg.sessionId, msg.id)
                                }
                            }
                        } else null,
                        onRegenerate = if (msg.role == "assistant") {
                            {
                                scope.launch {
                                    val all = chatDao.getMessagesOnce(msg.sessionId)
                                    val lastUser = all.lastOrNull { it.role == "user" && it.id < msg.id }
                                    if (lastUser != null) {
                                        chatDao.deleteMessagesFrom(msg.sessionId, msg.id)
                                        sendUserPrompt(lastUser.content)
                                    }
                                }
                            }
                        } else null
                    )
                }

                if (isStreaming) {
                    item(key = "streaming_live") {
                        MessageBubble(
                            message = ChatMessageEntity(
                                sessionId = activeSessionId ?: 0L,
                                role = "assistant",
                                content = streamingAnswer.ifBlank { "..." },
                                thinkingContent = streamingThinking
                            ),
                            onCopy = {},
                            onSpeak = {},
                            onEditResend = null,
                            onRegenerate = null
                        )
                    }
                }
            }

            // Quick Mode Chips (Thinking, Web Search, Vision)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = prefs.inference.thinkingModeEnabled,
                    onClick = {
                        scope.launch {
                            container.settingsRepository.updateInference(
                                prefs.inference.copy(thinkingModeEnabled = !prefs.inference.thinkingModeEnabled)
                            )
                        }
                    },
                    label = { Text("Thinking") },
                    leadingIcon = { Icon(Icons.Outlined.Psychology, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = prefs.webSearchEnabled,
                    onClick = {
                        scope.launch {
                            container.settingsRepository.setWebSearchEnabled(!prefs.webSearchEnabled)
                        }
                    },
                    label = { Text("Web") },
                    leadingIcon = { Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    label = { Text("Vision (${pendingImages.size})") },
                    leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }

            // Composer Row
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    if (isListening) {
                        container.voiceEngine.stopListening()
                    } else if (ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                    ) {
                        container.voiceEngine.startListening(
                            onResult = { spoken -> inputText = if (inputText.isBlank()) spoken else "$inputText $spoken" },
                            onError = { err -> statusNotice = err }
                        )
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }) {
                    Icon(
                        Icons.Outlined.Mic,
                        contentDescription = "Voice Input",
                        tint = if (isListening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Message KHAN AI... (/calc, /time)") },
                    modifier = Modifier.weight(1f),
                    maxLines = 4
                )

                Spacer(Modifier.width(6.dp))

                if (isStreaming) {
                    IconButton(onClick = { container.inferenceEngine.stopGeneration() }) {
                        Icon(Icons.Outlined.Stop, contentDescription = "Stop", tint = MaterialTheme.colorScheme.error)
                    }
                } else {
                    IconButton(onClick = {
                        val toSend = inputText
                        inputText = ""
                        sendUserPrompt(toSend)
                    }) {
                        Icon(Icons.Outlined.Send, contentDescription = "Send", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessageEntity,
    onCopy: () -> Unit,
    onSpeak: () -> Unit,
    onEditResend: (() -> Unit)?,
    onRegenerate: (() -> Unit)?
) {
    val isUser = message.role == "user"
    var showThinking by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
            else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(if (isUser) 0.88f else 0.96f)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (message.thinkingContent.isNotBlank()) {
                    TextButton(
                        onClick = { showThinking = !showThinking },
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(
                            if (showThinking) "Hide Thinking" else "Show Thinking",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    if (showThinking) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        ) {
                            Text(
                                text = message.thinkingContent,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }

                // Clean Markdown / Fenced Code Block renderer
                FormattedContent(message.content)

                if (message.citationsJoined.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Sources: ${message.citationsJoined.replace("|", " • ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (message.tokensPerSecond > 0f) {
                        Text(
                            text = "${message.tokenCount} tok • ${"%.1f".format(message.tokensPerSecond)} t/s",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Row {
                        IconButton(onClick = onCopy, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(16.dp))
                        }
                        if (!isUser) {
                            IconButton(onClick = onSpeak, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Outlined.VolumeUp, contentDescription = "Read Aloud", modifier = Modifier.size(16.dp))
                            }
                        }
                        onEditResend?.let {
                            IconButton(onClick = it, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit", modifier = Modifier.size(16.dp))
                            }
                        }
                        onRegenerate?.let {
                            IconButton(onClick = it, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Regenerate", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormattedContent(text: String) {
    val segments = remember(text) { text.split("```") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        segments.forEachIndexed { idx, segment ->
            val isCode = idx % 2 == 1
            if (isCode) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = segment.trim(),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp)
                    )
                }
            } else if (segment.isNotBlank()) {
                Text(
                    text = segment.trim(),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
