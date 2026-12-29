package com.peerless.autocall

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class AlarmService : Service() {

    companion object {
        const val CHANNEL_ID = "AutoCallAlarmChannel"
        const val ACTION_STOP_ALARM = "com.peerless.autocall.STOP_ALARM"
        var isAlarmRunning = false

        fun stopAlarm(context: Context) {
            isAlarmRunning = false
            val intent = Intent(context, AlarmService::class.java)
            context.stopService(intent)
        }
    }

    private var mediaPlayer: MediaPlayer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALARM) {
            stopSelf()
            return START_NOT_STICKY
        }

        val phone = intent?.getStringExtra("PHONE") ?: ""
        startForegroundNotification(phone)
        playAlarmSound()
        isAlarmRunning = true

        return START_NOT_STICKY
    }

    private fun startForegroundNotification(phone: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Auto Call Alarm",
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

        val openAppIntent = Intent(this, MainActivity::class.java)
        val openPendingIntent = PendingIntent.getActivity(
            this,
            1,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("অটো কল চলছে: $phone")
            .setContentText("কল শেষ হলে অটো বন্ধ হবে বা নিচের বাটন চাপুন")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "এলার্ম বন্ধ করুন", stopPendingIntent)
            .setOngoing(true)
            .build()

        startForeground(1001, notification)
    }

    private fun playAlarmSound() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()

            // লাউড স্পিকার চালু করা এবং এলার্ম ভলিউম ফুল করে দেওয়া
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.mode = AudioManager.MODE_NORMAL
            audioManager.isSpeakerphoneOn = true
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

    override fun onDestroy() {
        isAlarmRunning = false
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
            mediaPlayer = null

            // এলার্ম বন্ধ হলে স্পিকারফোন স্বাভাবিক অবস্থায় ফিরিয়ে আনা
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.isSpeakerphoneOn = false
        } catch (e: Exception) {
            e.printStackTrace()
        }
        super.onDestroy()
    }
}
