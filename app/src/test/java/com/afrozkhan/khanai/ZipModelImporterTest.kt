package com.afrozkhan.khanai

import com.afrozkhan.khanai.engine.ImageModelFormat
import com.afrozkhan.khanai.engine.ZipModelImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipModelImporterTest {
    @Test
    fun blocksZipSlipTraversal() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("../../evil.sh"))
            zos.write("echo pwned".toByteArray())
            zos.closeEntry()
        }
        val tmpDir = createTempDir(prefix = "khan_zip_test")
        try {
            var threw = false
            try {
                ZipModelImporter.importAndValidate(ByteArrayInputStream(baos.toByteArray()), tmpDir, true)
            } catch (e: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Zip-Slip entry must be rejected", threw)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun detectsDiffusersAndFlagsConversionRequirement() {
        val report = ZipModelImporter.inspectStructure(
            relativePaths = listOf("model_index.json", "unet/diffusion_pytorch_model.safetensors", "vae/config.json", "text_encoder/config.json", "scheduler/scheduler_config.json"),
            rootDir = File("."),
            totalBytes = 1024L,
            isQualcommSoc = true
        )
        assertEquals(ImageModelFormat.HUGGINGFACE_DIFFUSERS, report.format)
        assertFalse(report.isExecutableOnAndroid)
        assertTrue(report.missingFiles.isEmpty())
    }

    @Test
    fun detectsCompleteMnnPackageAsExecutable() {
        val report = ZipModelImporter.inspectStructure(
            relativePaths = listOf("unet.mnn", "vae_decoder.mnn", "clip_text_encoder.mnn"),
            rootDir = File("."),
            totalBytes = 2048L,
            isQualcommSoc = false
        )
        assertEquals(ImageModelFormat.ANDROID_MNN_QNN, report.format)
        assertTrue(report.isExecutableOnAndroid)
    }
}
