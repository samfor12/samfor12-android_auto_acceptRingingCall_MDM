package com.example.autocallanswer

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * 前台服务：
 *  1. 通过 PhoneStateListener 监听来电状态；
 *  2. 来电响铃后，按用户配置的延迟自动调用 acceptRingingCall() 接听；
 *  3. 以前台服务形式常驻，配合常驻通知避免被系统回收。
 *
 * 说明：foregroundServiceType 使用 dataSync（而非 phoneCall），
 * 因为 phoneCall 类型要求应用是默认拨号器或持有 MANAGE_OWN_CALLS 权限。
 */
class CallAnswerService : Service() {

    companion object {
        private const val TAG = "CallAnswerService"
        private const val CHANNEL_ID = "auto_answer"
        private const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "com.example.autocallanswer.action.STOP"
        // WakeLock 兜底超时：覆盖最大延迟 120s + 余量，防止泄漏
        private const val MAX_WAKE_LOCK_TIMEOUT_MS = 180_000L

        fun start(context: Context) {
            val i = Intent(context, CallAnswerService::class.java)
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CallAnswerService::class.java))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var telephonyManager: TelephonyManager
    private lateinit var telecomManager: TelecomManager
    private lateinit var settings: SettingsManager

    private var phoneStateListener: PhoneStateListener? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val answerRunnable = Runnable { answerCall() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = SettingsManager(this)
        telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        telecomManager = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        registerCallListener()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        // 被系统回收后尽量重建
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        releaseWakeLock()
        unregisterCallListener()
        super.onDestroy()
    }

    private fun registerCallListener() {
        if (!hasPermission(Manifest.permission.READ_PHONE_STATE)) {
            Log.w(TAG, "缺少 READ_PHONE_STATE 权限，无法监听来电状态")
            return
        }
        unregisterCallListener()
        phoneStateListener = object : PhoneStateListener() {
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                handleCallState(state, phoneNumber)
            }
        }
        @Suppress("DEPRECATION")
        telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)
    }

    private fun unregisterCallListener() {
        phoneStateListener?.let {
            @Suppress("DEPRECATION")
            telephonyManager.listen(it, PhoneStateListener.LISTEN_NONE)
        }
        phoneStateListener = null
    }

    private fun handleCallState(state: Int, phoneNumber: String?) {
        if (!settings.isEnabled()) return
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                val delay = settings.getDelaySeconds().coerceAtLeast(0)
                Log.i(TAG, "检测到来电($phoneNumber)，将在 ${delay}s 后自动接听")
                // 锁屏后 CPU 会深度休眠导致定时器不按时触发，这里持有 WakeLock 保持 CPU 唤醒
                acquireWakeLock()
                handler.removeCallbacks(answerRunnable)
                handler.postDelayed(answerRunnable, delay * 1000L)
            }
            TelephonyManager.CALL_STATE_OFFHOOK,
            TelephonyManager.CALL_STATE_IDLE -> {
                // 已接通或挂断，取消未执行的接听任务并释放 WakeLock
                handler.removeCallbacks(answerRunnable)
                releaseWakeLock()
            }
        }
    }

    private fun answerCall() {
        if (!hasPermission(Manifest.permission.ANSWER_PHONE_CALLS)) {
            Log.w(TAG, "缺少 ANSWER_PHONE_CALLS 权限，无法接听")
            releaseWakeLock()
            return
        }
        try {
            telecomManager.acceptRingingCall()
            Log.i(TAG, "已调用 acceptRingingCall() 接听电话")
        } catch (e: SecurityException) {
            Log.e(TAG, "接听失败（可能缺少权限）：${e.message}")
        } finally {
            releaseWakeLock()
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$TAG:answer").apply {
            setReferenceCounted(false)
            acquire(MAX_WAKE_LOCK_TIMEOUT_MS)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): android.app.Notification {
        val contentPi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 1,
            Intent(this, CallAnswerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setContentIntent(contentPi)
            .addAction(android.R.drawable.ic_delete, getString(R.string.notification_stop), stopPi)
            .setOngoing(true)
            .build()
    }
}
