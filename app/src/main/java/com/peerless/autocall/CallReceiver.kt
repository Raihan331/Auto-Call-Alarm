package com.peerless.autocall

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import java.util.Calendar

class CallReceiver : BroadcastReceiver() {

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

        // ১. স্ক্রিন ওয়েক আপ
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(
            PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "ScheduleCall:WakeLock"
        )
        wakeLock.acquire(15000L)

        // ২. এলার্ম সার্ভিস চালু করা (৫ সেকেন্ড এলার্ম বাজবে -> তারপর বন্ধ হয়ে কল যাবে)
        val serviceIntent = Intent(context, AlarmService::class.java).apply {
            putExtra("PHONE", phone)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }

        // ৩. পরবর্তী কল শিডিউল করা (যদি শেষের সময় পার না হয়ে থাকে)
        if (intervalMinutes > 0 && id != -1) {
            val nextTriggerTime = System.currentTimeMillis() + (intervalMinutes * 60 * 1000L)
            val shouldRepeat = if (endHour != -1 && endMinute != -1) {
                val endCal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, endHour)
                    set(Calendar.MINUTE, endMinute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                nextTriggerTime <= endCal.timeInMillis
            } else {
                true
            }

            if (shouldRepeat) {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val nextIntent = Intent(context, CallReceiver::class.java).apply {
                    putExtra("ID", id)
                    putExtra("PHONE", phone)
                    putExtra("INTERVAL", intervalMinutes)
                    putExtra("END_HOUR", endHour)
                    putExtra("END_MINUTE", endMinute)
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
}
