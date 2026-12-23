package com.afrozkhan.khanai.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.afrozkhan.khanai.data.local.LocalModelEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class VisionValidationResult(
    val isSupported: Boolean,
    val message: String
)

class VisionManager(private val context: Context) {

    private val cacheDir = File(context.cacheDir, "vision_attachments").apply { mkdirs() }

    fun validateModelForVision(model: LocalModelEntity?): VisionValidationResult {
        if (model == null) {
            return VisionValidationResult(false, "Load a GGUF model first.")
        }
        val mmproj = model.mmprojPath
        if (mmproj.isNullOrBlank() || !File(mmproj).exists()) {
            return VisionValidationResult(
                false,
                "${model.name} has no paired mmproj vision projector. Attach a compatible mmproj .gguf file in Model Manager."
            )
        }
        return VisionValidationResult(true, "Vision projector ready (${File(mmproj).name}).")
    }

    /**
     * Downscales gallery/camera images to <= 1024px longest edge to prevent mobile OOM.
     */
    suspend fun prepareImageAttachment(uri: Uri, maxEdgePx: Int = 1024): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                var sample = 1
                while (bounds.outWidth / sample > maxEdgePx || bounds.outHeight / sample > maxEdgePx) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, decodeOpts)
                } ?: error("Unable to decode image.")

                val outFile = File(cacheDir, "img_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                }
                bmp.recycle()
                outFile
            }
        }
}
