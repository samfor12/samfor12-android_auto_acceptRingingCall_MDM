package com.example.autocallanswer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.switchmaterial.SwitchMaterial

class MainActivity : AppCompatActivity() {

    private lateinit var settings: SettingsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        settings = SettingsManager(this)

        val switchEnabled = findViewById<SwitchMaterial>(R.id.switchEnabled)
        val editDelay = findViewById<EditText>(R.id.editDelay)
        val tvStatus = findViewById<TextView>(R.id.tvStatus)
        val btnSave = findViewById<Button>(R.id.btnSave)
        val btnPermission = findViewById<Button>(R.id.btnPermission)
        val btnBattery = findViewById<Button>(R.id.btnBattery)

        switchEnabled.isChecked = settings.isEnabled()
        editDelay.setText(settings.getDelaySeconds().toString())

        switchEnabled.setOnCheckedChangeListener { _, checked ->
            settings.setEnabled(checked)
            if (checked) {
                CallAnswerService.start(this)
            } else {
                CallAnswerService.stop(this)
            }
            refreshStatus(tvStatus)
        }

        btnSave.setOnClickListener {
            val value = editDelay.text.toString().toIntOrNull() ?: 3
            settings.setDelaySeconds(value.coerceIn(0, 120))
            Toast.makeText(
                this,
                "已保存：来电后 ${settings.getDelaySeconds()} 秒自动接听",
                Toast.LENGTH_SHORT
            ).show()
        }

        btnPermission.setOnClickListener { requestRuntimePermissions() }
        btnBattery.setOnClickListener { BatteryUtils.requestIgnoreBatteryOptimizations(this) }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus(findViewById(R.id.tvStatus))
    }

    private fun requestRuntimePermissions() {
        val permissions = mutableListOf(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.ANSWER_PHONE_CALLS
        )
        if (Build.VERSION.SDK_INT >= 33) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = permissions.filter { !has(it) }
        if (missing.isEmpty()) {
            Toast.makeText(this, "权限已全部授予", Toast.LENGTH_SHORT).show()
        } else {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), REQUEST_PERMISSIONS)
        }
    }

    private fun refreshStatus(tv: TextView) {
        val sb = StringBuilder()
        sb.append("开关：").append(if (settings.isEnabled()) "已启用" else "已关闭").append('\n')
        sb.append("延迟：").append(settings.getDelaySeconds()).append(" 秒\n\n")
        sb.append("READ_PHONE_STATE：").append(statusOf(Manifest.permission.READ_PHONE_STATE)).append('\n')
        sb.append("READ_CALL_LOG：").append(statusOf(Manifest.permission.READ_CALL_LOG)).append('\n')
        sb.append("ANSWER_PHONE_CALLS：").append(statusOf(Manifest.permission.ANSWER_PHONE_CALLS)).append('\n')
        if (Build.VERSION.SDK_INT >= 33) {
            sb.append("POST_NOTIFICATIONS：").append(statusOf(Manifest.permission.POST_NOTIFICATIONS)).append('\n')
        }
        sb.append("忽略电池优化：").append(if (BatteryUtils.isIgnoring(this)) "是" else "否")
        tv.text = sb.toString()
    }

    private fun statusOf(permission: String) = if (has(permission)) "已授予" else "未授予"

    private fun has(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val REQUEST_PERMISSIONS = 100
    }
}
