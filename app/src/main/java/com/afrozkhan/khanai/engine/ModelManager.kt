package com.afrozkhan.khanai.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.afrozkhan.khanai.data.local.LocalModelEntity
import com.afrozkhan.khanai.data.local.ModelDao
import com.afrozkhan.khanai.hardware.HardwareProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

data class HfModelSummary(
    val repoId: String,
    val downloads: Long,
    val likes: Int,
    val ggufFiles: List<String> = emptyList()
)

data class DownloadProgress(
    val fileName: String,
    val url: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val isPaused: Boolean = false,
    val isDownloading: Boolean = false,
    val error: String? = null
) {
    val percent: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

class ModelManager(
    private val context: Context,
    private val modelDao: ModelDao
) {
    private val modelsDir: File = File(context.filesDir, "models").apply { mkdirs() }
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val _downloadState = MutableStateFlow<DownloadProgress?>(null)
    val downloadState: StateFlow<DownloadProgress?> = _downloadState.asStateFlow()

    @Volatile
    private var pauseFlag = false
    private var activeJob: Job? = null

    suspend fun importLocalGguf(uri: Uri, category: String = "General"): Result<LocalModelEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                val displayName = queryFileName(uri) ?: "model_${System.currentTimeMillis()}.gguf"
                require(displayName.lowercase().endsWith(".gguf")) {
                    "Only .gguf model files are supported for local LLM inference."
                }
                val destFile = File(modelsDir, displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
                context.contentResolver.openInputStream(uri)?.use { input ->
                    // Verify GGUF magic bytes ("GGUF") before copying entire file
                    val header = ByteArray(4)
                    val read = input.read(header)
                    require(read == 4 && String(header, Charsets.US_ASCII) == "GGUF") {
                        "Invalid file header: expected GGUF magic bytes."
                    }
                    FileOutputStream(destFile).use { out ->
                        out.write(header)
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n <= 0) break
                            out.write(buffer, 0, n)
                        }
                    }
                } ?: error("Unable to open selected file URI.")

                registerModelFile(destFile, displayName.removeSuffix(".gguf"), category)
            }
        }

    suspend fun attachMmproj(model: LocalModelEntity, uri: Uri): Result<LocalModelEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fileName = queryFileName(uri) ?: "mmproj_${model.id}.gguf"
                val destFile = File(modelsDir, "mmproj_${model.id}_${fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                    }
                } ?: error("Unable to read mmproj file.")

                val updated = model.copy(mmprojPath = destFile.absolutePath, supportsVision = true)
                modelDao.updateModel(updated)
                updated
            }
        }

    suspend fun searchHuggingFaceGguf(query: String): Result<List<HfModelSummary>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = java.net.URLEncoder.encode(query.trim(), "UTF-8")
                val url = "https://huggingface.co/api/models?search=$encoded&filter=gguf&sort=downloads&direction=-1&limit=15"
                val req = Request.Builder().url(url).get().build()
                client.newCall(req).execute().use { resp ->
                    require(resp.isSuccessful) { "Hugging Face search failed (HTTP ${resp.code})" }
                    val body = resp.body?.string().orEmpty()
                    val arr = JSONArray(body)
                    val list = mutableListOf<HfModelSummary>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val id = obj.optString("id")
                        if (id.isNotBlank()) {
                            list.add(
                                HfModelSummary(
                                    repoId = id,
                                    downloads = obj.optLong("downloads", 0L),
                                    likes = obj.optInt("likes", 0)
                                )
                            )
                        }
                    }
                    list
                }
            }
        }

    suspend fun fetchRepoGgufFiles(repoId: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://huggingface.co/api/models/$repoId/tree/main"
                val req = Request.Builder().url(url).get().build()
                client.newCall(req).execute().use { resp ->
                    require(resp.isSuccessful) { "Could not inspect repo files (HTTP ${resp.code})" }
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    val files = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        val path = arr.getJSONObject(i).optString("path")
                        if (path.lowercase().endsWith(".gguf")) {
                            files.add(path)
                        }
                    }
                    files
                }
            }
        }

    /**
     * Streams a GGUF file directly to disk with HTTP Range resume support.
     * Never buffers the model in RAM.
     */
    suspend fun downloadGgufResumable(url: String, fileName: String, category: String = "Downloaded"): Result<LocalModelEntity> =
        withContext(Dispatchers.IO) {
            pauseFlag = false
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val partFile = File(modelsDir, "$safeName.part")
            val finalFile = File(modelsDir, safeName)

            val existingBytes = if (partFile.exists()) partFile.length() else 0L
            _downloadState.value = DownloadProgress(
                fileName = safeName,
                url = url,
                downloadedBytes = existingBytes,
                totalBytes = -1L,
                isDownloading = true
            )

            try {
                val reqBuilder = Request.Builder().url(url)
                if (existingBytes > 0L) {
                    reqBuilder.addHeader("Range", "bytes=$existingBytes-")
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        throw IllegalStateException("Download failed: HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty download body")
                    val contentLen = body.contentLength()
                    val totalBytes = if (resp.code == 206 && contentLen > 0) existingBytes + contentLen else contentLen

                    RandomAccessFile(partFile, "rw").use { raf ->
                        if (resp.code == 206) {
                            raf.seek(existingBytes)
                        } else {
                            raf.setLength(0L)
                        }
                        var written = if (resp.code == 206) existingBytes else 0L
                        val buf = ByteArray(64 * 1024)
                        val input = body.byteStream()
                        var lastEmit = 0L
                        while (true) {
                            if (pauseFlag) {
                                _downloadState.value = DownloadProgress(
                                    fileName = safeName,
                                    url = url,
                                    downloadedBytes = written,
                                    totalBytes = totalBytes,
                                    isPaused = true,
                                    isDownloading = false
                                )
                                throw CancellationException("Download paused by user")
                            }
                            val n = input.read(buf)
                            if (n <= 0) break
                            raf.write(buf, 0, n)
                            written += n
                            val now = System.currentTimeMillis()
                            if (now - lastEmit > 250L) {
                                lastEmit = now
                                _downloadState.value = DownloadProgress(
                                    fileName = safeName,
                                    url = url,
                                    downloadedBytes = written,
                                    totalBytes = totalBytes,
                                    isDownloading = true
                                )
                            }
                        }
                    }
                }
                if (finalFile.exists()) finalFile.delete()
                partFile.renameTo(finalFile)
                val entity = registerModelFile(finalFile, safeName.removeSuffix(".gguf"), category)
                _downloadState.value = null
                Result.success(entity)
            } catch (ce: CancellationException) {
                Result.failure(ce)
            } catch (t: Throwable) {
                _downloadState.value = _downloadState.value?.copy(
                    isDownloading = false,
                    error = t.message ?: "Download error"
                )
                Result.failure(t)
            }
        }

    fun pauseDownload() {
        pauseFlag = true
    }

    suspend fun renameModel(model: LocalModelEntity, newName: String) = withContext(Dispatchers.IO) {
        modelDao.updateModel(model.copy(name = newName.trim().ifBlank { model.name }))
    }

    suspend fun deleteModel(model: LocalModelEntity) = withContext(Dispatchers.IO) {
        runCatching { File(model.filePath).delete() }
        model.mmprojPath?.let { runCatching { File(it).delete() } }
        modelDao.deleteModel(model)
    }

    fun checkCompatibility(model: LocalModelEntity, hw: HardwareProfile): String {
        return when {
            model.estimatedRamMb <= hw.safeModelBudgetMb ->
                "Compatible (${model.estimatedRamMb} MB est. vs ${hw.availableRamMb} MB free)"
            model.estimatedRamMb <= hw.totalRamMb * 0.75 ->
                "Tight RAM (${model.estimatedRamMb} MB est.) — use SPEED preset / Q4_0 KV cache"
            else ->
                "Exceeds safe RAM budget on ${hw.deviceModel} (${model.estimatedRamMb} MB est.)"
        }
    }

    private suspend fun registerModelFile(file: File, cleanName: String, category: String): LocalModelEntity {
        val sizeBytes = file.length()
        val estRamMb = ((sizeBytes / (1024L * 1024L)) * 1.22).toLong().coerceAtLeast(256L)
        val quant = Regex("(Q[2-8]_[A-Z0-9_]+|F16|BF16|IQ[1-4]_[A-Z]+)", RegexOption.IGNORE_CASE)
            .find(file.name)?.value?.uppercase() ?: "GGUF"
        val arch = detectArchFromName(file.name)
        val supportsReasoning = ReasoningParser.supportsReasoningByName(file.name)
        val entity = LocalModelEntity(
            name = cleanName,
            filePath = file.absolutePath,
            fileSizeBytes = sizeBytes,
            quantType = quant,
            architecture = arch,
            category = category,
            supportsVision = false,
            supportsReasoning = supportsReasoning,
            estimatedRamMb = estRamMb
        )
        val id = modelDao.insertModel(entity)
        return entity.copy(id = id)
    }

    private fun detectArchFromName(name: String): String {
        val l = name.lowercase()
        return when {
            l.contains("qwen") -> "Qwen"
            l.contains("llama") -> "Llama"
            l.contains("gemma") -> "Gemma"
            l.contains("phi") -> "Phi"
            l.contains("mistral") -> "Mistral"
            l.contains("deepseek") -> "DeepSeek"
            else -> "GGUF"
        }
    }

    private fun queryFileName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return uri.lastPathSegment
    }
}
