package com.afrozkhan.khanai.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val modelId: Long? = null,
    val systemPrompt: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val role: String, // "user" | "assistant" | "system"
    val content: String,
    val thinkingContent: String = "",
    val imagePathsJoined: String = "",
    val citationsJoined: String = "",
    val tokenCount: Int = 0,
    val tokensPerSecond: Float = 0f,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "local_models")
data class LocalModelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val filePath: String,
    val mmprojPath: String? = null,
    val fileSizeBytes: Long,
    val quantType: String,
    val architecture: String,
    val category: String = "General",
    val supportsVision: Boolean = false,
    val supportsReasoning: Boolean = false,
    val estimatedRamMb: Long,
    val customSystemPrompt: String? = null,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val mimeType: String,
    val filePath: String,
    val pageCount: Int,
    val chunkCount: Int,
    val fileSizeBytes: Long,
    val indexedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "document_chunks",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("documentId")]
)
data class DocumentChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentId: Long,
    val documentTitle: String,
    val pageNumber: Int,
    val chunkIndex: Int,
    val text: String
)

@Entity(tableName = "image_models")
data class ImageModelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val format: String, // DIFFUSERS | SAFETENSORS | MNN_QNN | UNKNOWN
    val rootDirPath: String,
    val isExecutableOnDevice: Boolean,
    val validationSummary: String,
    val missingFilesJoined: String,
    val sizeBytes: Long,
    val importedAt: Long = System.currentTimeMillis()
)
