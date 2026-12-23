package com.afrozkhan.khanai.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.afrozkhan.khanai.data.local.AppPreferences
import com.afrozkhan.khanai.di.AppContainer
import com.afrozkhan.khanai.ui.chat.ChatScreen
import com.afrozkhan.khanai.ui.documents.DocumentLibraryScreen
import com.afrozkhan.khanai.ui.imagegen.ImageGenScreen
import com.afrozkhan.khanai.ui.models.ModelManagerScreen
import com.afrozkhan.khanai.ui.settings.SettingsScreen

enum class NavTab(val label: String, val icon: ImageVector) {
    CHAT("Chat", Icons.Outlined.ChatBubbleOutline),
    MODELS("Models", Icons.Outlined.Memory),
    DOCS("Docs", Icons.Outlined.Description),
    IMAGE_GEN("Images", Icons.Outlined.AutoAwesome),
    SETTINGS("Settings", Icons.Outlined.Tune)
}

@Composable
fun KhanAiRoot(
    container: AppContainer,
    prefs: AppPreferences
) {
    var activeTab by rememberSaveable { mutableStateOf(NavTab.CHAT) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isTablet = maxWidth >= 720.dp

        if (isTablet) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail {
                    NavTab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    ActiveScreen(activeTab, container, prefs, isTablet = true)
                }
            }
        } else {
            Scaffold(
                bottomBar = {
                    NavigationBar {
                        NavTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
                    ActiveScreen(activeTab, container, prefs, isTablet = false)
                }
            }
        }
    }
}

@Composable
private fun ActiveScreen(
    tab: NavTab,
    container: AppContainer,
    prefs: AppPreferences,
    isTablet: Boolean
) {
    when (tab) {
        NavTab.CHAT -> ChatScreen(container = container, prefs = prefs, isTablet = isTablet)
        NavTab.MODELS -> ModelManagerScreen(container = container, prefs = prefs)
        NavTab.DOCS -> DocumentLibraryScreen(container = container)
        NavTab.IMAGE_GEN -> ImageGenScreen(container = container)
        NavTab.SETTINGS -> SettingsScreen(container = container, prefs = prefs)
    }
}
