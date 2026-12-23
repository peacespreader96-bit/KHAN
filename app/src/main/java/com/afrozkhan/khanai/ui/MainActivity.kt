package com.afrozkhan.khanai.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.afrozkhan.khanai.KhanAiApp
import com.afrozkhan.khanai.ui.theme.KhanAiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as KhanAiApp).container
        setContent {
            val prefs by container.settingsRepository.preferencesFlow.collectAsState(
                initial = com.afrozkhan.khanai.data.local.AppPreferences()
            )
            KhanAiTheme(darkTheme = prefs.darkTheme) {
                KhanAiRoot(container = container, prefs = prefs)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            (application as KhanAiApp).container.voiceEngine.shutdown()
        }
    }
}
