package com.peerless.autocall

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class AlarmService : Service() {

    companion object {
        const val CHANNEL_ID = "ScheduleCallChannel"
        const val ACTION_STOP_ALARM = "com.peerless.autocall.STOP_ALARM"
        var isAlarmRunning = false

        fun stopAlarm(context: Context) {
            isAlarmRunning = false
            val intent = Intent(context, AlarmService::class.java)
            context.stopService(intent)
        }
    }

    private var mediaPlayer: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var callRunnable: Runnable? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALARM) {
            callRunnable?.let { handler.removeCallbacks(it) }
            stopSelf()
            return START_NOT_STICKY
        }

        val phone = intent?.getStringExtra("PHONE") ?: ""
        startForegroundNotification(phone)
        playAlarmSound()
        isAlarmRunning = true

        // ৫ সেকেন্ড এলার্ম বাজবে, তারপর এলার্ম বন্ধ হয়ে কল যাবে
        callRunnable = Runnable {
            stopAlarmAndRelease()
            makeCall(phone)
            stopSelf()
        }
        handler.postDelayed(callRunnable!!, 5000L)

        return START_NOT_STICKY
    }

    private fun startForegroundNotification(phone: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Schedule Call Alarm",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(channel)
        }

        val stopIntent = Intent(this, AlarmService::class.java).apply {
            action = ACTION_STOP_ALARM
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("৫ সেকেন্ড পর কল যাবে: $phone")
            .setContentText("কল বাতিল করতে নিচের বাটন চাপুন")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "বাতিল করুন", stopPendingIntent)
            .setOngoing(true)
            .build()

        startForeground(1001, notification)
    }

    private fun playAlarmSound() {
        try {
            stopAlarmAndRelease()

            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVolume, 0)

            val prefs = getSharedPreferences("AutoCallPrefs", Context.MODE_PRIVATE)
            val savedUriStr = prefs.getString("alarm_music_uri", null)
            val alarmUri: Uri = if (!savedUriStr.isNullOrEmpty()) {
                Uri.parse(savedUriStr)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            }

            mediaPlayer = MediaPlayer().apply {
                setDataSource(applicationContext, alarmUri)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun makeCall(phone: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            try {
                val callIntent = Intent(Intent.ACTION_CALL).apply {
                    data = Uri.parse("tel:$phone")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                startActivity(callIntent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun stopAlarmAndRelease() {
        isAlarmRunning = false
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
            mediaPlayer = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        callRunnable?.let { handler.removeCallbacks(it) }
        stopAlarmAndRelease()
        super.onDestroy()
    }
}
