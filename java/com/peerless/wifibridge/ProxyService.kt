package com.peerless.wifibridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

class ProxyService : Service() {

    private var serverSocket: ServerSocket? = null
    private var isRunning = false
    private val executor = Executors.newCachedThreadPool()

    companion object {
        const val PORT = 8080
        const val CHANNEL_ID = "WifiBridgeChannel"
        var runningState = false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            stopProxy()
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundNotification()
        startProxyServer()
        return START_STICKY
    }

    private fun startForegroundNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "WifiBridge Service",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("WifiBridge Active")
            .setContentText("Proxy running on Port $PORT | Build by PEERLESS")
            .setSmallIcon(android.R.drawable.stat_sys_tether_wifi)
            .build()
        startForeground(1, notification)
    }

    private fun startProxyServer() {
        if (isRunning) return
        isRunning = true
        runningState = true

        executor.execute {
            try {
                serverSocket = ServerSocket(PORT)
                while (isRunning) {
                    val client = serverSocket?.accept() ?: break
                    executor.execute { handleClient(client) }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun handleClient(client: Socket) {
        try {
            val clientIn = client.getInputStream()
            val clientOut = client.getOutputStream()
            val buffer = ByteArray(8192)
            val bytesRead = clientIn.read(buffer)
            if (bytesRead <= 0) {
                client.close()
                return
            }

            val request = String(buffer, 0, bytesRead)
            val lines = request.split("\r\n")
            val firstLine = lines.firstOrNull()?.split(" ") ?: return
            if (firstLine.size < 2) return

            val method = firstLine[0]
            val target = firstLine[1]

            if (method.equals("CONNECT", ignoreCase = true)) {
                val hostPort = target.split(":")
                val host = hostPort[0]
                val port = if (hostPort.size > 1) hostPort[1].toIntOrNull() ?: 443 else 443

                val remote = Socket(host, port)
                clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                clientOut.flush()

                val t1 = Thread { pipe(clientIn, remote.getOutputStream()) }
                val t2 = Thread { pipe(remote.getInputStream(), clientOut) }
                t1.start(); t2.start()
                t1.join(); t2.join()
                remote.close()
            } else {
                var host = ""
                var port = 80
                for (line in lines) {
                    if (line.startsWith("Host:", ignoreCase = true)) {
                        val parts = line.substring(5).trim().split(":")
                        host = parts[0]
                        if (parts.size > 1) port = parts[1].toIntOrNull() ?: 80
                        break
                    }
                }
                if (host.isNotEmpty()) {
                    val remote = Socket(host, port)
                    val remoteOut = remote.getOutputStream()
                    remoteOut.write(buffer, 0, bytesRead)
                    remoteOut.flush()

                    val t1 = Thread { pipe(clientIn, remoteOut) }
                    val t2 = Thread { pipe(remote.getInputStream(), clientOut) }
                    t1.start(); t2.start()
                    t1.join(); t2.join()
                    remote.close()
                }
            }
        } catch (_: Exception) {
        } finally {
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun pipe(input: InputStream, output: OutputStream) {
        try {
            val buf = ByteArray(8192)
            var len: Int
            while (input.read(buf).also { len = it } != -1) {
                output.write(buf, 0, len)
                output.flush()
            }
        } catch (_: Exception) {}
    }

    private fun stopProxy() {
        isRunning = false
        runningState = false
        try { serverSocket?.close() } catch (_: Exception) {}
    }

    override fun onDestroy() {
        stopProxy()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
