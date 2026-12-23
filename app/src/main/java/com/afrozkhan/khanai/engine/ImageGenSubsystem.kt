package com.afrozkhan.khanai.engine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.afrozkhan.khanai.data.local.ImageModelDao
import com.afrozkhan.khanai.data.local.ImageModelEntity
import com.afrozkhan.khanai.hardware.DeviceHardwareDetector
import com.afrozkhan.khanai.hardware.TargetDeviceTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

data class ImageGenParams(
    val prompt: String,
    val negativePrompt: String = "",
    val width: Int = 512,
    val height: Int = 512,
    val steps: Int = 20,
    val seed: Long = -1L
)

sealed class ImageGenState {
    data object Idle : ImageGenState()
    data class Running(val step: Int, val totalSteps: Int) : ImageGenState()
    data class Completed(val imagePath: String) : ImageGenState()
    data class Error(val message: String) : ImageGenState()
}

class ImageGenSubsystem(
    private val context: Context,
    private val imageModelDao: ImageModelDao,
    private val hardwareDetector: DeviceHardwareDetector
) {
    private val rootDir = File(context.filesDir, "image_models").apply { mkdirs() }
    private val _state = MutableStateFlow<ImageGenState>(ImageGenState.Idle)
    val state: StateFlow<ImageGenState> = _state.asStateFlow()

    @Volatile
    private var cancelFlag = false

    suspend fun importZipModel(uri: Uri, modelName: String): Result<ImageModelEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                val hw = hardwareDetector.inspect()
                val isQualcomm = hw.tier == TargetDeviceTier.XIAOMI_PAD_6_SD870 ||
                    hw.tier == TargetDeviceTier.REDMI_NOTE_10_PRO_MAX_SD732G ||
                    hw.socLabel.contains("snapdragon", ignoreCase = true)

                val targetDir = File(rootDir, "pkg_${System.currentTimeMillis()}")
                val report = context.contentResolver.openInputStream(uri)?.use { stream ->
                    ZipModelImporter.importAndValidate(stream, targetDir, isQualcomm)
                } ?: error("Unable to open ZIP archive.")

                val entity = ImageModelEntity(
                    name = modelName.ifBlank { "Image Package" },
                    format = report.format.name,
                    rootDirPath = report.extractedRoot.absolutePath,
                    isExecutableOnDevice = report.isExecutableOnAndroid,
                    validationSummary = report.summary,
                    missingFilesJoined = report.missingFiles.joinToString("|"),
                    sizeBytes = report.totalSizeBytes
                )
                val id = imageModelDao.insertImageModel(entity)
                entity.copy(id = id)
            }
        }

    suspend fun generateImage(model: ImageModelEntity, params: ImageGenParams) =
        withContext(Dispatchers.IO) {
            cancelFlag = false
            if (!model.isExecutableOnDevice) {
                _state.value = ImageGenState.Error(
                    "Cannot execute ${model.name}: ${model.validationSummary}"
                )
                return@withContext
            }
            // Honest capability check: MNN/QNN runtime native shared library must be bundled/linked
            val runtimeAvailable = runCatching { System.loadLibrary("khan_sd_mnn"); true }.getOrDefault(false)
            if (!runtimeAvailable) {
                _state.value = ImageGenState.Error(
                    "Model package '${model.name}' passed validation, but the optional MNN/QNN native diffusion backend library (libkhan_sd_mnn.so) is not bundled in this build."
                )
                return@withContext
            }
            _state.value = ImageGenState.Running(0, params.steps)
        }

    fun cancel() {
        cancelFlag = true
        _state.value = ImageGenState.Idle
    }

    suspend fun saveToGallery(sourceFile: File, displayName: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "$displayName.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/KHAN_AI")
                    }
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create MediaStore entry.")
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { it.copyTo(out) }
                }
                uri
            }
        }

    suspend fun deleteImageModel(model: ImageModelEntity) = withContext(Dispatchers.IO) {
        runCatching { File(model.rootDirPath).deleteRecursively() }
        imageModelDao.deleteImageModel(model)
    }
}
