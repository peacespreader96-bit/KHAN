package com.afrozkhan.khanai.di

import android.content.Context
import com.afrozkhan.khanai.data.local.KhanDatabase
import com.afrozkhan.khanai.data.local.SettingsRepository
import com.afrozkhan.khanai.engine.DocumentIntelligence
import com.afrozkhan.khanai.engine.ImageGenSubsystem
import com.afrozkhan.khanai.engine.InferenceEngine
import com.afrozkhan.khanai.engine.ModelManager
import com.afrozkhan.khanai.engine.ToolsEngine
import com.afrozkhan.khanai.engine.VisionManager
import com.afrozkhan.khanai.engine.VoiceEngine
import com.afrozkhan.khanai.hardware.DeviceHardwareDetector

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val hardwareDetector = DeviceHardwareDetector(appContext)
    val database = KhanDatabase.build(appContext)
    val settingsRepository = SettingsRepository(appContext)
    val inferenceEngine = InferenceEngine(hardwareDetector)
    val modelManager = ModelManager(appContext, database.modelDao())
    val visionManager = VisionManager(appContext)
    val imageGenSubsystem = ImageGenSubsystem(appContext, database.imageModelDao(), hardwareDetector)
    val documentIntelligence = DocumentIntelligence(appContext, database.documentDao())
    val toolsEngine = ToolsEngine(appContext)
    val voiceEngine = VoiceEngine(appContext)
}
