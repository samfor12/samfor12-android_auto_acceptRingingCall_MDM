package com.example.autocallanswer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 开机自启：设备重启后自动拉起前台服务，恢复来电监听。
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON") {
            val settings = SettingsManager(context)
            if (settings.isEnabled() && settings.isAutoStartOnBoot()) {
                CallAnswerService.start(context)
            }
        }
    }
}
