package com.inkpage.reader.util

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * 应用界面语言（跟随系统 / 中文 / English）。
 *
 * 使用 SharedPreferences 同步存储：语言必须在 Activity attachBaseContext
 * 阶段同步读取，DataStore 的异步读取无法满足。
 */
object AppLanguage {

    const val SYSTEM = "system"
    const val ZH = "zh"
    const val EN = "en"

    private const val PREFS_NAME = "app_language"
    private const val KEY_LANGUAGE = "language"

    /** 当前语言偏好（system / zh / en）。 */
    fun get(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, SYSTEM) ?: SYSTEM

    /** 保存语言偏好；生效需重建 Activity。 */
    fun set(context: Context, language: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, language)
            .apply()
    }

    /**
     * 按语言偏好包装 Context（Activity/Service 的 attachBaseContext，
     * 以及 ViewModel 中用 applicationContext 取字符串时使用）。
     */
    fun wrap(context: Context): Context {
        val language = get(context)
        if (language == SYSTEM) return context
        val locale = if (language == EN) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return context.createConfigurationContext(config)
    }
}
