package com.afrozkhan.khanai.hardware

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import java.io.File

enum class TargetDeviceTier {
    XIAOMI_PAD_6_SD870,
    OPPO_RENO_6_D900,
    REDMI_NOTE_10_PRO_MAX_SD732G,
    GENERIC_ANDROID
}

enum class AccelerationBackend(val label: String) {
    CPU_NEON("CPU (ARM64 NEON)"),
    VULKAN_EXPERIMENTAL("Vulkan GPU (Experimental)"),
    AUTO("Auto (Hardware-Selected)")
}

enum class ThermalLevel(val label: String, val threadScale: Float) {
    NOMINAL("Normal", 1.0f),
    WARM("Warm", 0.85f),
    HOT("Throttling", 0.6f),
    CRITICAL("Critical", 0.4f)
}

data class HardwareProfile(
    val deviceModel: String,
    val socLabel: String,
    val tier: TargetDeviceTier,
    val cpuCores: Int,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val safeModelBudgetMb: Long,
    val vulkanSupported: Boolean,
    val openClPresent: Boolean,
    val recommendedThreads: Int,
    val recommendedContext: Int,
    val recommendedBackend: AccelerationBackend,
    val thermalLevel: ThermalLevel,
    val recommendedModelNote: String
)

class DeviceHardwareDetector(private val context: Context) {

    fun inspect(): HardwareProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val totalMb = memInfo.totalMem / (1024L * 1024L)
        val availMb = memInfo.availMem / (1024L * 1024L)
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)

        val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val soc = resolveSocIdentifier()
        val tier = classifyTier(model, soc)

        val vulkanOk = context.packageManager.hasSystemFeature(
            PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL,
            1
        )
        val openClOk = listOf(
            "/system/vendor/lib64/libOpenCL.so",
            "/vendor/lib64/libOpenCL.so",
            "/system/lib64/libOpenCL.so"
        ).any { File(it).exists() }

        val thermal = readThermalLevel()
        val budgetMb = ((availMb * 0.60).toLong()).coerceAtLeast(512L)

        return when (tier) {
            TargetDeviceTier.XIAOMI_PAD_6_SD870 -> HardwareProfile(
                deviceModel = model,
                socLabel = "Snapdragon 870 (Adreno 650)",
                tier = tier,
                cpuCores = cores,
                totalRamMb = totalMb,
                availableRamMb = availMb,
                safeModelBudgetMb = budgetMb,
                vulkanSupported = vulkanOk,
                openClPresent = openClOk,
                recommendedThreads = (6 * thermal.threadScale).toInt().coerceIn(2, 6),
                recommendedContext = 4096,
                recommendedBackend = AccelerationBackend.CPU_NEON,
                thermalLevel = thermal,
                recommendedModelNote = "Optimal for 3B-7B Q4_K_M GGUF models; tablet split-pane active."
            )

            TargetDeviceTier.OPPO_RENO_6_D900 -> HardwareProfile(
                deviceModel = model,
                socLabel = "MediaTek Dimensity 900 (Mali-G68 MC4)",
                tier = tier,
                cpuCores = cores,
                totalRamMb = totalMb,
                availableRamMb = availMb,
                safeModelBudgetMb = budgetMb,
                vulkanSupported = vulkanOk,
                openClPresent = openClOk,
                recommendedThreads = (4 * thermal.threadScale).toInt().coerceIn(2, 6),
                recommendedContext = 3072,
                recommendedBackend = AccelerationBackend.CPU_NEON,
                thermalLevel = thermal,
                recommendedModelNote = "Best with 1.5B-4B Q4_K_M GGUF models; CPU NEON avoids Mali shader stalls."
            )

            TargetDeviceTier.REDMI_NOTE_10_PRO_MAX_SD732G -> HardwareProfile(
                deviceModel = model,
                socLabel = "Snapdragon 732G (Adreno 618)",
                tier = tier,
                cpuCores = cores,
                totalRamMb = totalMb,
                availableRamMb = availMb,
                safeModelBudgetMb = budgetMb,
                vulkanSupported = vulkanOk,
                openClPresent = openClOk,
                recommendedThreads = (4 * thermal.threadScale).toInt().coerceIn(2, 4),
                recommendedContext = 2048,
                recommendedBackend = AccelerationBackend.CPU_NEON,
                thermalLevel = thermal,
                recommendedModelNote = "Best with 1B-3B Q4_K_M GGUF models; keeps thermals and RAM steady."
            )

            TargetDeviceTier.GENERIC_ANDROID -> {
                val baseThreads = (cores / 2).coerceIn(2, 6)
                HardwareProfile(
                    deviceModel = model,
                    socLabel = soc.ifBlank { Build.HARDWARE },
                    tier = tier,
                    cpuCores = cores,
                    totalRamMb = totalMb,
                    availableRamMb = availMb,
                    safeModelBudgetMb = budgetMb,
                    vulkanSupported = vulkanOk,
                    openClPresent = openClOk,
                    recommendedThreads = (baseThreads * thermal.threadScale).toInt().coerceIn(2, 6),
                    recommendedContext = if (totalMb >= 7000) 3072 else 2048,
                    recommendedBackend = AccelerationBackend.CPU_NEON,
                    thermalLevel = thermal,
                    recommendedModelNote = "Auto-tuned for ${totalMb}MB RAM (${cores} cores)."
                )
            }
        }
    }

    fun readThermalLevel(): ThermalLevel {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ThermalLevel.NOMINAL
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE,
            PowerManager.THERMAL_STATUS_LIGHT -> ThermalLevel.NOMINAL
            PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.WARM
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalLevel.HOT
            else -> ThermalLevel.CRITICAL
        }
    }

    private fun resolveSocIdentifier(): String {
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else ""
        return listOf(socModel, Build.HARDWARE, Build.BOARD)
            .firstOrNull { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
            .orEmpty()
    }

    companion object {
        fun classifyTier(deviceModel: String, soc: String): TargetDeviceTier {
            val combined = "$deviceModel $soc".lowercase()
            return when {
                combined.contains("23043rp34") || combined.contains("pipa") ||
                    combined.contains("pad 6") || combined.contains("sm8250") ->
                    TargetDeviceTier.XIAOMI_PAD_6_SD870

                combined.contains("cph2251") || combined.contains("reno6") ||
                    combined.contains("reno 6") || combined.contains("mt6877") ->
                    TargetDeviceTier.OPPO_RENO_6_D900

                combined.contains("sweetin") || combined.contains("m2101k6i") ||
                    combined.contains("note 10 pro") || combined.contains("sm7150") ->
                    TargetDeviceTier.REDMI_NOTE_10_PRO_MAX_SD732G

                else -> TargetDeviceTier.GENERIC_ANDROID
            }
        }
    }
}
