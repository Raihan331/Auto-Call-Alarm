package com.peerless.autocall

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat

class CallReceiver : BroadcastReceiver() {

    companion object {
        var activeRingtone: Ringtone? = null

        fun stopAlarm() {
            try {
                activeRingtone?.stop()
                activeRingtone = null
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // ফোন রিস্টার্ট হলে সেভ করা সব শিডিউল আবার চালু করবে
            MainActivity.rescheduleAll(context)
            return
        }

        val id = intent.getIntExtra("ID", -1)
        val phone = intent.getStringExtra("PHONE") ?: return
        val intervalMinutes = intent.getIntExtra("INTERVAL", 0)

        // ১. স্ক্রিন বন্ধ থাকলে ওয়েক আপ করা
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(
            PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "AutoCall:WakeLock"
        )
        wakeLock.acquire(15000L)

        // ২. এলার্ম বাজানো
        try {
            stopAlarm()
            var alarmUri: Uri? = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            if (alarmUri == null) {
                alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            }
            activeRingtone = RingtoneManager.getRingtone(context, alarmUri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                activeRingtone?.isLooping = true
            }
            activeRingtone?.play()
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // ৩. অটোমেটিক কল করা
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            try {
                val callIntent = Intent(Intent.ACTION_CALL).apply {
                    data = Uri.parse("tel:$phone")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(callIntent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // ৪. যদি রিপিট ইন্টারভাল (কত মিনিট পর পর) সেট করা থাকে, তবে পরবর্তী কল শিডিউল করা
        if (intervalMinutes > 0 && id != -1) {
            val nextTriggerTime = System.currentTimeMillis() + (intervalMinutes * 60 * 1000L)
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val nextIntent = Intent(context, CallReceiver::class.java).apply {
                putExtra("ID", id)
                putExtra("PHONE", phone)
                putExtra("INTERVAL", intervalMinutes)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                id,
                nextIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerTime, pendingIntent)
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, nextTriggerTime, pendingIntent)
            }
        }
    }
}
