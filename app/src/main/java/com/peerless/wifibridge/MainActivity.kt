package com.peerless.wifibridge

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.ActivityCompat
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.FileReader
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvDeviceList: TextView
    private lateinit var btnToggleBridge: Button

    private var wifiP2pManager: WifiP2pManager? = null
    private var wifiP2pChannel: WifiP2pManager.Channel? = null

    private var activeMode = "None"
    private var p2pSsid = ""
    private var p2pPass = ""
    private var p2pConnectedClients: List<WifiP2pDevice> = emptyList()
    private var isUnlocked = false

    private val handler = Handler(Looper.getMainLooper())
    private val deviceRefreshRunnable = object : Runnable {
        override fun run() {
            if (ProxyService.runningState) {
                refreshConnectedDevices()
                handler.postDelayed(this, 4000)
            }
        }
    }

    private val lockLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                isUnlocked = true
            } else {
                Toast.makeText(this, "Authentication required!", Toast.LENGTH_SHORT).show()
                finish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences("WifiBridgePrefs", Context.MODE_PRIVATE)
        AppCompatDelegate.setDefaultNightMode(
            if (prefs.getBoolean("night_mode", false)) AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_NO
        )

        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        tvDeviceList = findViewById(R.id.tvDeviceList)
        btnToggleBridge = findViewById(R.id.btnToggleBridge)
        val btnSettings = findViewById<Button>(R.id.btnSettings)
        val btnRefreshDevices = findViewById<Button>(R.id.btnRefreshDevices)

        wifiP2pManager = getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
        wifiP2pChannel = wifiP2pManager?.initialize(this, mainLooper, null)

        checkDeviceLockSecurity()
        requestRuntimePermissions()

        btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        btnRefreshDevices.setOnClickListener {
            refreshConnectedDevices()
            Toast.makeText(this, "Device list updated", Toast.LENGTH_SHORT).show()
        }

        btnToggleBridge.setOnClickListener {
            if (ProxyService.runningState) {
                stopAllSharing()
            } else {
                startSmartSharing()
            }
        }
    }

    private fun checkDeviceLockSecurity() {
        val prefs = getSharedPreferences("WifiBridgePrefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("device_lock", false) && !isUnlocked) {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            if (km.isKeyguardSecure) {
                @Suppress("DEPRECATION")
                val intent = km.createConfirmDeviceCredentialIntent(
                    "WifiBridge Security",
                    "Unlock to access WifiBridge"
                )
                if (intent != null) {
                    lockLauncher.launch(intent)
                }
            }
        }
    }

    private fun requestRuntimePermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.NEARBY_WIFI_DEVICES)
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 200)
    }

    private fun startSmartSharing() {
        val prefs = getSharedPreferences("WifiBridgePrefs", Context.MODE_PRIVATE)
        val useShizuku = prefs.getBoolean("shizuku_enabled", true)
        val useWifiDirect = prefs.getBoolean("wifi_direct_enabled", true)
        val customSsid = prefs.getString("custom_ssid", "WifiBridgePeerless") ?: "WifiBridgePeerless"
        val customPass = prefs.getString("custom_password", "12345678") ?: "12345678"

        // Start Local HTTP/HTTPS Proxy Bridge
        val proxyIntent = Intent(this, ProxyService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(proxyIntent)
        } else {
            startService(proxyIntent)
        }
        ProxyService.runningState = true

        // Priority 1: Try Shizuku
        if (useShizuku && isShizukuReady()) {
            val shizukuSuccess = triggerHotspotViaShizuku(customSsid, customPass)
            if (shizukuSuccess) {
                activeMode = "Shizuku System Hotspot"
                p2pSsid = customSsid
                p2pPass = customPass
                updateUI()
                handler.post(deviceRefreshRunnable)
                return
            }
        }

        // Priority 2: Fallback to Wi-Fi Direct
        if (useWifiDirect) {
            startWifiDirectGroup(customSsid, customPass)
        } else {
            activeMode = "Proxy Only (Enable Shizuku or Wi-Fi Direct in Settings)"
            updateUI()
            handler.post(deviceRefreshRunnable)
        }
    }

    private fun isShizukuReady(): Boolean {
        return try {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    private fun triggerHotspotViaShizuku(ssid: String, pass: String): Boolean {
        return try {
            val safeSsid = ssid.replace("\"", "")
            val safePass = pass.replace("\"", "")
            val cmd = arrayOf(
                "sh", "-c",
                "cmd wifi start-softap \"$safeSsid\" wpa2 \"$safePass\""
            )
            val process = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }.invoke(null, cmd, null, null) as Process

            val output = process.inputStream.bufferedReader().readText()
            val error = process.errorStream.bufferedReader().readText()
            val exitCode = process.waitFor()

            if (exitCode != 0 || error.isNotEmpty() || output.contains("Unknown command", true)) {
                return false
            }

            // Wait 1 second and verify if SoftAP interface actually started
            Thread.sleep(1000)
            isSoftApInterfaceActive()
        } catch (_: Exception) {
            false
        }
    }

    private fun isSoftApInterfaceActive(): Boolean {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (intf.isUp && (intf.name.contains("ap") || intf.name.contains("swlan"))) {
                    return true
                }
            }
        } catch (_: Exception) {}
        return false
    }

    @SuppressLint("MissingPermission")
    private fun startWifiDirectGroup(customSsid: String, customPass: String) {
        val manager = wifiP2pManager
        val channel = wifiP2pChannel
        if (manager == null || channel == null) {
            activeMode = "Wi-Fi Direct Not Supported"
            updateUI()
            return
        }

        val listener = object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                activeMode = "Wi-Fi Direct (Active)"
                handler.postDelayed({ fetchWifiDirectGroupInfo() }, 1200)
                handler.post(deviceRefreshRunnable)
            }

            override fun onFailure(reason: Int) {
                activeMode = "Wi-Fi Direct Failed (Code: $reason) - Turn on Location/Wi-Fi"
                updateUI()
                try {
                    startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                } catch (_: Exception) {}
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val formattedSsid = if (customSsid.startsWith("DIRECT-")) customSsid else "DIRECT-PB-$customSsid"
                val config = WifiP2pConfig.Builder()
                    .setNetworkName(formattedSsid)
                    .setPassphrase(customPass)
                    .build()
                manager.createGroup(channel, config, listener)
                return
            } catch (_: Exception) {
                // Fallback to default createGroup if device rejects custom config
            }
        }

        manager.createGroup(channel, listener)
    }

    @SuppressLint("MissingPermission")
    private fun fetchWifiDirectGroupInfo() {
        val manager = wifiP2pManager ?: return
        val channel = wifiP2pChannel ?: return
        manager.requestGroupInfo(channel) { group ->
            if (group != null) {
                p2pSsid = group.networkName ?: ""
                p2pPass = group.passphrase ?: ""
                p2pConnectedClients = group.clientList?.toList() ?: emptyList()
                updateUI()
                refreshConnectedDevices()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopAllSharing() {
        val stopIntent = Intent(this, ProxyService::class.java).apply { action = "STOP" }
        startService(stopIntent)
        ProxyService.runningState = false
        handler.removeCallbacks(deviceRefreshRunnable)

        wifiP2pChannel?.let { ch ->
            wifiP2pManager?.removeGroup(ch, null)
        }

        if (activeMode.contains("Shizuku") && isShizukuReady()) {
            try {
                val cmd = arrayOf("sh", "-c", "cmd wifi stop-softap")
                Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                ).apply { isAccessible = true }.invoke(null, cmd, null, null)
            } catch (_: Exception) {}
        }

        activeMode = "Stopped"
        p2pSsid = ""
        p2pPass = ""
        p2pConnectedClients = emptyList()
        tvDeviceList.text = "No devices connected."
        updateUI()
    }

    private fun refreshConnectedDevices() {
        if (activeMode.contains("Wi-Fi Direct")) {
            fetchWifiDirectGroupInfo()
        }

        val sb = StringBuilder()
        var count = 0

        for (client in p2pConnectedClients) {
            count++
            sb.append("$count. ${client.deviceName.ifEmpty { "P2P Device" }}\n")
            sb.append("   MAC: ${client.deviceAddress}\n\n")
        }

        try {
            BufferedReader(FileReader("/proc/net/arp")).use { br ->
                var line: String?
                while (br.readLine().also { line = it } != null) {
                    val parts = line!!.trim().split(Regex("\\s+"))
                    if (parts.size >= 6 && parts[0] != "IP") {
                        val ip = parts[0]
                        val flags = parts[2]
                        val mac = parts[3]
                        val iface = parts[5]
                        if (mac != "00:00:00:00:00:00" && flags != "0x0" &&
                            (iface.contains("ap") || iface.contains("p2p") || iface.contains("swlan") || ip.startsWith("192.168.49.") || ip.startsWith("192.168.43."))
                        ) {
                            count++
                            sb.append("$count. IP: $ip\n")
                            sb.append("   MAC: $mac ($iface)\n\n")
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        tvDeviceList.text = if (count == 0) {
            "Waiting for devices to connect...\n(Set Proxy IP & Port 8080 on the other device)"
        } else {
            "Total Connected: $count\n\n$sb"
        }
    }

    private fun getLocalBridgeIp(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (intf.name.contains("p2p") || intf.name.contains("ap") || intf.name.contains("swlan")) {
                    val addrs = intf.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (!addr.isLoopbackAddress && addr is Inet4Address) {
                            return addr.hostAddress ?: continue
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        return if (activeMode.contains("Wi-Fi Direct")) "192.168.49.1" else "192.168.43.1"
    }

    private fun updateUI() {
        val ip = getLocalBridgeIp()
        if (ProxyService.runningState) {
            btnToggleBridge.text = "Stop Sharing"
            val wifiDirectInfo = if (p2pSsid.isNotEmpty()) {
                "\nWi-Fi Name: $p2pSsid\nPassword: $p2pPass"
            } else ""

            tvStatus.text = "Status: ACTIVE\nMode: $activeMode$wifiDirectInfo\nProxy Host: $ip\nProxy Port: ${ProxyService.PORT}"
        } else {
            btnToggleBridge.text = "Start Sharing Wi-Fi"
            tvStatus.text = "Status: STOPPED\nReady (Shizuku + Wi-Fi Direct Auto)"
        }
    }

    override fun onResume() {
        super.onResume()
        updateUI()
    }
}
