package com.mychattingpro.core.localization

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import java.util.Locale

private class LocalizedContextWrapper(
    base: Context,
    private val localizedContext: Context
) : ContextWrapper(base) {
    override fun getResources(): Resources = localizedContext.resources
    override fun getAssets(): AssetManager = localizedContext.assets
    override fun getTheme(): Resources.Theme = baseContext.theme
    override fun createConfigurationContext(overrideConfiguration: Configuration): Context {
        return LocalizedContextWrapper(
            baseContext,
            localizedContext.createConfigurationContext(overrideConfiguration)
        )
    }
}

object LocaleManager {
    private fun buildLocalizedConfiguration(base: Context, language: AppLanguage): Configuration {
        val locale = language.toLocale()
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(LocaleList(locale))
        }
        config.setLayoutDirection(locale)
        return config
    }

    fun applyLanguageConfiguration(context: Context, language: AppLanguage) {
        val locale = language.toLocale()
        Locale.setDefault(locale)
        val res = context.resources
        val currentLocale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            res.configuration.locales.takeIf { !it.isEmpty }?.get(0)
        } else {
            @Suppress("DEPRECATION")
            res.configuration.locale
        }
        if (currentLocale?.toLanguageTag() != locale.toLanguageTag()) {
            val config = buildLocalizedConfiguration(context, language)
            @Suppress("DEPRECATION")
            res.updateConfiguration(config, res.displayMetrics)
        }
    }

    fun localizedContext(base: Context, language: AppLanguage): Context {
        val config = buildLocalizedConfiguration(base, language)
        val configured = base.createConfigurationContext(config)
        return LocalizedContextWrapper(base, configured)
    }

    suspend fun localizedContext(
        base: Context,
        prefsStore: com.mychattingpro.core.datastore.AppPreferencesDataStore
    ): Context {
        val lang = runCatching { prefsStore.current().language }.getOrDefault(AppLanguage.ENGLISH)
        return localizedContext(base, lang)
    }

    fun localizedString(
        base: Context,
        language: AppLanguage,
        @androidx.annotation.StringRes resId: Int,
        vararg formatArgs: Any
    ): String {
        val ctx = localizedContext(base, language)
        return if (formatArgs.isEmpty()) ctx.getString(resId) else ctx.getString(resId, *formatArgs)
    }

    suspend fun localizedString(
        base: Context,
        prefsStore: com.mychattingpro.core.datastore.AppPreferencesDataStore,
        @androidx.annotation.StringRes resId: Int,
        vararg formatArgs: Any
    ): String {
        val ctx = localizedContext(base, prefsStore)
        return if (formatArgs.isEmpty()) ctx.getString(resId) else ctx.getString(resId, *formatArgs)
    }
}

@Composable
fun ProvideAppLocalization(
    language: AppLanguage,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val localizedContext = remember(
        baseContext,
        language,
        baseConfig.uiMode,
        baseConfig.orientation,
        baseConfig.fontScale
    ) {
        LocaleManager.applyLanguageConfiguration(baseContext, language)
        baseContext.applicationContext?.takeIf { it !== baseContext }?.let { appCtx ->
            LocaleManager.applyLanguageConfiguration(appCtx, language)
        }
        LocaleManager.localizedContext(baseContext, language)
    }
    SideEffect {
        LocaleManager.applyLanguageConfiguration(baseContext, language)
    }
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val updatedConfig = remember(localizedContext) { localizedContext.resources.configuration }

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides updatedConfig,
        LocalLayoutDirection provides layoutDirection,
        content = content
    )
}
