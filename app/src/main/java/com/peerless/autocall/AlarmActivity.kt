package com.peerless.autocall

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class AlarmActivity : AppCompatActivity() {

    private var mediaPlayer: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var callRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences("AutoCallPrefs", Context.MODE_PRIVATE)
        val alarmEnabled = prefs.getBoolean("alarm_enabled", true)
        val alarmDurationSec = prefs.getInt("alarm_duration_sec", 5)
        val runInForeground = prefs.getBoolean("run_in_foreground", true)

        // শুধুমাত্র ফোরগ্রাউন্ড মোড চালু থাকলেই স্ক্রিন অন হবে
        if (runInForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                )
            }
        }

        super.onCreate(savedInstanceState)

        val phone = intent.getStringExtra("PHONE") ?: ""
        val id = intent.getIntExtra("ID", -1)
        val intervalMinutes = intent.getIntExtra("INTERVAL", 0)
        val endHour = intent.getIntExtra("END_HOUR", -1)
        val endMinute = intent.getIntExtra("END_MINUTE", -1)

        // ১. পরবর্তী রিপিট কল শিডিউল করা
        if (intervalMinutes > 0 && id != -1) {
            MainActivity.scheduleNextRepeat(this, id, phone, intervalMinutes, endHour, endMinute)
        }

        // ব্যাকগ্রাউন্ড মোডে থাকলে অ্যাপের কোনো UI দেখাবে না এবং স্ক্রিনও অন করবে না
        if (!runInForeground) {
            moveTaskToBack(true)
        } else {
            val layout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(0xFF121212.toInt())
                setPadding(40, 40, 40, 40)
            }

            val tvInfo = TextView(this).apply {
                text = if (alarmEnabled) "$alarmDurationSec সেকেন্ড পর কল যাবে:\n$phone" else "কল যাচ্ছে:\n$phone"
                textSize = 22f
                setTextColor(0xFFFFFFFF.toInt())
                gravity = Gravity.CENTER
            }

            val btnCancel = Button(this).apply {
                text = "কল বাতিল করুন"
                setBackgroundColor(0xFFD32F2F.toInt())
                setTextColor(0xFFFFFFFF.toInt())
                setOnClickListener {
                    cancelAndExit()
                }
            }

            layout.addView(tvInfo)
            layout.addView(btnCancel)
            setContentView(layout)
        }

        // যদি এলার্ম বন্ধ থাকে তবে সরাসরি কল করে বন্ধ হবে
        if (!alarmEnabled) {
            makeCall(phone, runInForeground)
            finish()
            return
        }

        // ২. এলার্ম বাজানো
        playAlarmSound()

        // ৩. নির্ধারিত সেকেন্ড পর এলার্ম বন্ধ করে কল করা
        callRunnable = Runnable {
            stopAlarm()
            makeCall(phone, runInForeground)
            finish()
        }
        handler.postDelayed(callRunnable!!, alarmDurationSec * 1000L)
    }

    private fun playAlarmSound() {
        try {
            stopAlarm()
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)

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
            Toast.makeText(this, "এলার্ম এরর: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun makeCall(phone: String, runInForeground: Boolean) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            try {
                if (!runInForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    // ব্যাকগ্রাউন্ডে TelecomManager দিয়ে কল শুরু করা
                    val telecomManager = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                    val uri = Uri.fromParts("tel", phone, null)
                    val extras = Bundle().apply {
                        putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, false)
                    }
                    telecomManager.placeCall(uri, extras)
                } else {
                    val callIntent = Intent(Intent.ACTION_CALL).apply {
                        data = Uri.parse("tel:$phone")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    startActivity(callIntent)
                }
            } catch (e: Exception) {
                Toast.makeText(this, "কল এরর: ${e.message}", Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(this, "CALL_PHONE পারমিশন দেওয়া নেই!", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopAlarm() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
            mediaPlayer = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun cancelAndExit() {
        callRunnable?.let { handler.removeCallbacks(it) }
        stopAlarm()
        finish()
    }

    override fun onDestroy() {
        callRunnable?.let { handler.removeCallbacks(it) }
        stopAlarm()
        super.onDestroy()
    }
}
