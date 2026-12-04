package com.example.autocallanswer

import android.content.Context
import android.content.SharedPreferences

/**
 * 保存应用设置（开关、延迟秒数、是否开机自启）。
 */
class SettingsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    fun setEnabled(value: Boolean) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    fun getDelaySeconds(): Int = prefs.getInt(KEY_DELAY, DEFAULT_DELAY)

    fun setDelaySeconds(value: Int) = prefs.edit().putInt(KEY_DELAY, value).apply()

    fun isAutoStartOnBoot(): Boolean = prefs.getBoolean(KEY_BOOT, true)

    fun setAutoStartOnBoot(value: Boolean) = prefs.edit().putBoolean(KEY_BOOT, value).apply()

    companion object {
        private const val PREFS_NAME = "auto_call_answer"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_DELAY = "delay_seconds"
        private const val KEY_BOOT = "boot"
        private const val DEFAULT_DELAY = 3
    }
}
