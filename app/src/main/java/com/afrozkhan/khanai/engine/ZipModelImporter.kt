package com.afrozkhan.khanai.engine

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

enum class ImageModelFormat(val label: String) {
    HUGGINGFACE_DIFFUSERS("Hugging Face Diffusers"),
    SAFETENSORS_BUNDLE("Safetensors Bundle"),
    ANDROID_MNN_QNN("Android MNN/QNN Package"),
    UNKNOWN("Unrecognized Package")
}

data class ZipValidationReport(
    val format: ImageModelFormat,
    val isExecutableOnAndroid: Boolean,
    val missingFiles: List<String>,
    val extractedRoot: File,
    val totalSizeBytes: Long,
    val summary: String
)

object ZipModelImporter {

    private const val MAX_EXTRACTED_BYTES = 12L * 1024L * 1024L * 1024L // 12 GB guard
    private const val MAX_ENTRY_COUNT = 2000

    /**
     * Safely inspects and extracts a ZIP archive without ever executing extracted files.
     * Enforces canonical Zip-Slip path containment checks on every entry.
     */
    fun importAndValidate(
        zipStream: InputStream,
        destinationDir: File,
        isQualcommSoc: Boolean
    ): ZipValidationReport {
        destinationDir.mkdirs()
        val canonicalDest = destinationDir.canonicalPath
        val extractedRelativePaths = mutableListOf<String>()
        var totalBytes = 0L
        var entryCount = 0

        ZipInputStream(zipStream).use { zis ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_ENTRY_COUNT) { "ZIP archive exceeds safe entry limit." }

                val outFile = File(destinationDir, entry.name)
                val canonicalOut = outFile.canonicalPath
                require(canonicalOut.startsWith(canonicalDest + File.separator) || canonicalOut == canonicalDest) {
                    "Blocked unsafe ZIP entry path traversal: ${entry.name}"
                }

                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val n = zis.read(buf)
                            if (n <= 0) break
                            totalBytes += n
                            require(totalBytes <= MAX_EXTRACTED_BYTES) {
                                "ZIP archive exceeds maximum safe extracted size."
                            }
                            fos.write(buf, 0, n)
                        }
                    }
                    // Explicitly strip execute permissions on every extracted file
                    outFile.setExecutable(false, false)
                    extractedRelativePaths.add(entry.name.replace('\\', '/').lowercase())
                }
                zis.closeEntry()
            }
        }

        return inspectStructure(extractedRelativePaths, destinationDir, totalBytes, isQualcommSoc)
    }

    fun inspectStructure(
        relativePaths: List<String>,
        rootDir: File,
        totalBytes: Long,
        isQualcommSoc: Boolean
    ): ZipValidationReport {
        val hasModelIndex = relativePaths.any { it.endsWith("model_index.json") }
        val hasSafetensors = relativePaths.any { it.endsWith(".safetensors") }
        val hasMnn = relativePaths.any { it.endsWith(".mnn") }
        val hasQnn = relativePaths.any { it.endsWith(".bin") && (it.contains("unet") || it.contains("qnn")) }

        return when {
            hasMnn || hasQnn -> {
                val missing = mutableListOf<String>()
                if (relativePaths.none { it.contains("unet") }) missing.add("UNet graph (unet*.mnn / .bin)")
                if (relativePaths.none { it.contains("vae") }) missing.add("VAE decoder (vae*.mnn / .bin)")
                if (relativePaths.none { it.contains("text_encoder") || it.contains("clip") }) {
                    missing.add("Text encoder / CLIP weights")
                }
                val qnnIncompatible = hasQnn && !hasMnn && !isQualcommSoc
                val executable = missing.isEmpty() && !qnnIncompatible
                val msg = when {
                    qnnIncompatible -> "QNN package requires a Qualcomm Snapdragon NPU; incompatible with this SoC."
                    missing.isNotEmpty() -> "MNN/QNN package is missing required components: ${missing.joinToString(", ")}."
                    else -> "Valid Android MNN/QNN image package ready for compatible backend execution."
                }
                ZipValidationReport(
                    format = ImageModelFormat.ANDROID_MNN_QNN,
                    isExecutableOnAndroid = executable,
                    missingFiles = missing,
                    extractedRoot = rootDir,
                    totalSizeBytes = totalBytes,
                    summary = msg
                )
            }

            hasModelIndex -> {
                val missing = mutableListOf<String>()
                if (relativePaths.none { it.contains("unet/") }) missing.add("unet/ directory")
                if (relativePaths.none { it.contains("vae/") }) missing.add("vae/ directory")
                if (relativePaths.none { it.contains("text_encoder") }) missing.add("text_encoder/ directory")
                if (relativePaths.none { it.contains("scheduler/") }) missing.add("scheduler/ directory")
                ZipValidationReport(
                    format = ImageModelFormat.HUGGINGFACE_DIFFUSERS,
                    isExecutableOnAndroid = false,
                    missingFiles = missing,
                    extractedRoot = rootDir,
                    totalSizeBytes = totalBytes,
                    summary = "Valid Hugging Face Diffusers layout detected. PyTorch/Diffusers weights must be converted to Android MNN or QNN before local execution."
                )
            }

            hasSafetensors -> {
                val missing = mutableListOf<String>()
                if (relativePaths.none { it.endsWith("config.json") || it.endsWith("tokenizer.json") }) {
                    missing.add("config.json / tokenizer assets")
                }
                ZipValidationReport(
                    format = ImageModelFormat.SAFETENSORS_BUNDLE,
                    isExecutableOnAndroid = false,
                    missingFiles = missing,
                    extractedRoot = rootDir,
                    totalSizeBytes = totalBytes,
                    summary = "Safetensors checkpoint detected. Direct FP16 Safetensors execution is not supported on 8 GB mobile RAM without MNN/QNN conversion."
                )
            }

            else -> ZipValidationReport(
                format = ImageModelFormat.UNKNOWN,
                isExecutableOnAndroid = false,
                missingFiles = listOf("model_index.json, *.mnn, or *.safetensors"),
                extractedRoot = rootDir,
                totalSizeBytes = totalBytes,
                summary = "Unrecognized ZIP structure. No supported Diffusers, Safetensors, or MNN/QNN model files found."
            )
        }
    }
}
