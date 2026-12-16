package com.peerless.wifibridge

import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.material.switchmaterial.SwitchMaterial
import rikka.shizuku.Shizuku

class SettingsActivity : AppCompatActivity() {

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            val prefs = getSharedPreferences("WifiBridgePrefs", Context.MODE_PRIVATE)
            prefs.edit().putBoolean("shizuku_enabled", granted).apply()
            findViewById<SwitchMaterial>(R.id.swShizuku).isChecked = granted
            Toast.makeText(
                this,
                if (granted) "Shizuku Permission Granted" else "Shizuku Permission Denied",
                Toast.LENGTH_SHORT
            ).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)

        val prefs = getSharedPreferences("WifiBridgePrefs", Context.MODE_PRIVATE)

        val etSsid = findViewById<EditText>(R.id.etSsid)
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val btnSaveWifiConfig = findViewById<Button>(R.id.btnSaveWifiConfig)

        val swNightMode = findViewById<SwitchMaterial>(R.id.swNightMode)
        val swDeviceLock = findViewById<SwitchMaterial>(R.id.swDeviceLock)
        val swShizuku = findViewById<SwitchMaterial>(R.id.swShizuku)
        val swWifiDirect = findViewById<SwitchMaterial>(R.id.swWifiDirect)
        val tvAppVersion = findViewById<TextView>(R.id.tvAppVersion)

        etSsid.setText(prefs.getString("custom_ssid", "WifiBridgePeerless"))
        etPassword.setText(prefs.getString("custom_password", "12345678"))

        swNightMode.isChecked = prefs.getBoolean("night_mode", false)
        swDeviceLock.isChecked = prefs.getBoolean("device_lock", false)
        swShizuku.isChecked = prefs.getBoolean("shizuku_enabled", true)
        swWifiDirect.isChecked = prefs.getBoolean("wifi_direct_enabled", true)
        tvAppVersion.text = "App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

        btnSaveWifiConfig.setOnClickListener {
            val ssid = etSsid.text.toString().trim()
            val pass = etPassword.text.toString().trim()

            if (ssid.isEmpty()) {
                etSsid.error = "Enter Wi-Fi Name"
                return@setOnClickListener
            }
            if (pass.length < 8) {
                etPassword.error = "Password must be at least 8 characters"
                return@setOnClickListener
            }

            prefs.edit()
                .putString("custom_ssid", ssid)
                .putString("custom_password", pass)
                .apply()

            Toast.makeText(this, "Saved! Restart sharing to apply.", Toast.LENGTH_SHORT).show()
        }

        swNightMode.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("night_mode", isChecked).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (isChecked) AppCompatDelegate.MODE_NIGHT_YES
                else AppCompatDelegate.MODE_NIGHT_NO
            )
        }

        swDeviceLock.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("device_lock", isChecked).apply()
        }

        swShizuku.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                if (Shizuku.pingBinder()) {
                    if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                        prefs.edit().putBoolean("shizuku_enabled", true).apply()
                    } else {
                        Shizuku.requestPermission(1001)
                    }
                } else {
                    prefs.edit().putBoolean("shizuku_enabled", true).apply()
                    Toast.makeText(
                        this,
                        "Shizuku not running. Will fallback to Wi-Fi Direct.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                prefs.edit().putBoolean("shizuku_enabled", false).apply()
            }
        }

        swWifiDirect.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("wifi_direct_enabled", isChecked).apply()
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        super.onDestroy()
    }
}
