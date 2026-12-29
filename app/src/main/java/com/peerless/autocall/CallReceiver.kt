package com.peerless.autocall

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import androidx.core.content.ContextCompat

class CallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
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
        wakeLock.acquire(10000L)

        // ২. সরাসরি অটোমেটিক কল করা (কোনো এলার্ম বাজবে না)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            try {
                val callIntent = Intent(Intent.ACTION_CALL).apply {
                    data = Uri.parse("tel:$phone")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                context.startActivity(callIntent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // ৩. যদি intervalMinutes > 0 হয় তবে পরবর্তী কল setAlarmClock দিয়ে শিডিউল হবে, আর 0 হলে শুধু ১ বারই কল যাবে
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

            val showIntent = Intent(context, MainActivity::class.java)
            val showPendingIntent = PendingIntent.getActivity(
                context,
                id,
                showIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarmClockInfo = AlarmManager.AlarmClockInfo(nextTriggerTime, showPendingIntent)
            alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
        }
    }
}
