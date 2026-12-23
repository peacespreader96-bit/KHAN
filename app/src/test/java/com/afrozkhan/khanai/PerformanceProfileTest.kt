package com.afrozkhan.khanai

import com.afrozkhan.khanai.hardware.AccelerationBackend
import com.afrozkhan.khanai.hardware.DeviceHardwareDetector
import com.afrozkhan.khanai.hardware.HardwareProfile
import com.afrozkhan.khanai.hardware.InferenceConfig
import com.afrozkhan.khanai.hardware.PerformancePreset
import com.afrozkhan.khanai.hardware.TargetDeviceTier
import com.afrozkhan.khanai.hardware.ThermalLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceProfileTest {
    @Test
    fun classifiesThreeTargetDevicesAccurately() {
        assertEquals(TargetDeviceTier.XIAOMI_PAD_6_SD870, DeviceHardwareDetector.classifyTier("Xiaomi 23043RP34I", "SM8250"))
        assertEquals(TargetDeviceTier.OPPO_RENO_6_D900, DeviceHardwareDetector.classifyTier("OPPO CPH2251", "MT6877"))
        assertEquals(TargetDeviceTier.REDMI_NOTE_10_PRO_MAX_SD732G, DeviceHardwareDetector.classifyTier("Redmi M2101K6I", "SM7150"))
    }

    @Test
    fun clampsUnsafeConfigParametersUnderThermalThrottle() {
        val hotHw = HardwareProfile(
            deviceModel = "OPPO Reno 6 5G",
            socLabel = "Dimensity 900",
            tier = TargetDeviceTier.OPPO_RENO_6_D900,
            cpuCores = 8,
            totalRamMb = 8192,
            availableRamMb = 2400,
            safeModelBudgetMb = 1440,
            vulkanSupported = true,
            openClPresent = false,
            recommendedThreads = 4,
            recommendedContext = 3072,
            recommendedBackend = AccelerationBackend.CPU_NEON,
            thermalLevel = ThermalLevel.HOT,
            recommendedModelNote = ""
        )
        val raw = InferenceConfig(contextLength = 16384, cpuThreads = 8, temperature = 9.0f)
        val safe = raw.validatedFor(hotHw)
        assertTrue(safe.contextLength <= 2048)
        assertTrue(safe.cpuThreads <= 5)
        assertTrue(safe.temperature <= 2.0f)
        assertEquals(PerformancePreset.BALANCED, safe.preset)
    }
}
