package com.openstream.app

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.openstream.app.core.designsystem.theme.OpenStreamTheme
import com.openstream.app.core.localization.AppLanguage
import com.openstream.app.core.localization.AppLocaleManager
import com.openstream.app.core.navigation.OpenStreamApp
import com.openstream.app.core.player.LocalActivity

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as OpenStreamApplication).container

        setContent {
            val selectedLanguage by appContainer.userPreferencesRepository.selectedLanguage
                .collectAsState(initial = AppLanguage.ENGLISH)

            // Preserve live system configuration (orientation, PiP, screen size) while applying locale
            val baseConfiguration = LocalConfiguration.current
            val currentContext = LocalContext.current

            val localizedConfiguration = remember(baseConfiguration, selectedLanguage) {
                Configuration(baseConfiguration).apply {
                    AppLocaleManager.applyLocaleToConfiguration(this, selectedLanguage)
                }
            }

            val localizedContext = remember(currentContext, localizedConfiguration) {
                currentContext.createConfigurationContext(localizedConfiguration)
            }

            CompositionLocalProvider(
                LocalActivity provides this,
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfiguration
            ) {
                OpenStreamTheme {
                    OpenStreamApp(
                        appContainer = appContainer,
                        onLanguageChange = { newLanguage ->
                            AppLocaleManager.setAppLocale(this, newLanguage)
                        }
                    )
                }
            }
        }
    }
}
