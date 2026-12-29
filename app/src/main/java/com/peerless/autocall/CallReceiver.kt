package com.peerless.autocall

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.util.Calendar

class CallReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_TRIGGER_CALL = "com.peerless.autocall.TRIGGER_CALL"
        var mediaPlayer: MediaPlayer? = null

        fun stopSound() {
            try {
                mediaPlayer?.stop()
                mediaPlayer?.release()
                mediaPlayer = null
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            MainActivity.rescheduleAll(context)
            return
        }

        val id = intent.getIntExtra("ID", -1)
        val phone = intent.getStringExtra("PHONE") ?: return
        val intervalMinutes = intent.getIntExtra("INTERVAL", 0)
        val endHour = intent.getIntExtra("END_HOUR", -1)
        val endMinute = intent.getIntExtra("END_MINUTE", -1)

        // ১. BroadcastReceiver যেন ৫ সেকেন্ড পর্যন্ত জীবিত থাকে
        val pendingResult = goAsync()

        // ২. স্ক্রিন ওয়েক আপ করা
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(
            PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "ScheduleCall:WakeLock"
        )
        wakeLock.acquire(15000L)

        // ৩. সরাসরি MediaPlayer দিয়ে ৫ সেকেন্ড এলার্ম বাজানো
        try {
            stopSound()
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)

            val prefs = context.getSharedPreferences("AutoCallPrefs", Context.MODE_PRIVATE)
            val savedUriStr = prefs.getString("alarm_music_uri", null)
            val alarmUri: Uri = if (!savedUriStr.isNullOrEmpty()) {
                Uri.parse(savedUriStr)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            }

            mediaPlayer = MediaPlayer().apply {
                setDataSource(context.applicationContext, alarmUri)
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
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, "এলার্ম এরর: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }

        // ৪. ৫ সেকেন্ড পর এলার্ম বন্ধ করে সরাসরি কল করা
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                stopSound()

                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                    val callIntent = Intent(Intent.ACTION_CALL).apply {
                        data = Uri.parse("tel:$phone")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(callIntent)
                } else {
                    Toast.makeText(context, "CALL_PHONE পারমিশন নেই!", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "কল এরর: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
                pendingResult.finish()
            }
        }, 5000L)

        // ৫. পরবর্তী কল শিডিউল করা (রাত ১২টার পরের সময়ও সঠিকভাবে হিসাব করবে)
        if (intervalMinutes > 0 && id != -1) {
            val nextTriggerTime = System.currentTimeMillis() + (intervalMinutes * 60 * 1000L)
            val shouldRepeat = if (endHour != -1 && endMinute != -1) {
                val endCal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, endHour)
                    set(Calendar.MINUTE, endMinute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (timeInMillis < System.currentTimeMillis()) {
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
                nextTriggerTime <= endCal.timeInMillis
            } else {
                true
            }

            if (shouldRepeat) {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val nextIntent = Intent(context, CallReceiver::class.java).apply {
                    action = ACTION_TRIGGER_CALL
                    putExtra("ID", id)
                    putExtra("PHONE", phone)
                    putExtra("INTERVAL", intervalMinutes)
                    putExtra("END_HOUR", endHour)
                    putExtra("END_MINUTE", endMinute)
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    id,
                    nextIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val showIntent = Intent(context, MainActivity::class.java)
                val showPi = PendingIntent.getActivity(
                    context,
                    id,
                    showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val alarmClockInfo = AlarmManager.AlarmClockInfo(nextTriggerTime, showPi)
                alarmManager.setAlarmClock(alarmClockInfo, pi)
            }
        }
    }
}
