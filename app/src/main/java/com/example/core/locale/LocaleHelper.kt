package com.example.core.locale

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import java.util.Locale

fun createLocalizedContext(baseContext: Context, languageCode: String): Context {
    val locale = when (languageCode) {
        "hi-Latn" -> Locale.forLanguageTag("hi-Latn")
        "or" -> Locale.forLanguageTag("or")
        "as" -> Locale.forLanguageTag("as")
        "ur" -> Locale.forLanguageTag("ur")
        else -> Locale.forLanguageTag(languageCode)
    }
    val config = Configuration(baseContext.resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    return baseContext.createConfigurationContext(config)
}

/**
 * Provides runtime Android XML string resources & RTL direction for the chosen shopkeeper UI language.
 */
@Composable
fun ProvideLocalizedApp(
    languageCode: String,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val spec = remember(languageCode) { LanguageRegistry.findByCode(languageCode) }
    val localizedContext = remember(baseContext, languageCode) {
        createLocalizedContext(baseContext, languageCode)
    }
    val localizedConfig = remember(localizedContext) { localizedContext.resources.configuration }
    val layoutDirection = if (spec.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedConfig,
        LocalLayoutDirection provides layoutDirection,
        content = content
    )
}
