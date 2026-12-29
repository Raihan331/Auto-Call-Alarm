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
        super.onCreate(savedInstanceState)

        // ফোন লক থাকলেও স্ক্রিন অন করার জন্য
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

        val phone = intent.getStringExtra("PHONE") ?: ""
        val id = intent.getIntExtra("ID", -1)
        val intervalMinutes = intent.getIntExtra("INTERVAL", 0)
        val endHour = intent.getIntExtra("END_HOUR", -1)
        val endMinute = intent.getIntExtra("END_MINUTE", -1)

        // সিম্পল ফুল-স্ক্রিন UI
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF121212.toInt())
            setPadding(40, 40, 40, 40)
        }

        val tvInfo = TextView(this).apply {
            text = "৫ সেকেন্ড পর কল যাবে:\n$phone"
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

        // ১. ৫ সেকেন্ড এলার্ম বাজানো
        playAlarmSound()

        // ২. পরবর্তী রিপিট কল শিডিউল করা (যদি সেট করা থাকে)
        if (intervalMinutes > 0 && id != -1) {
            MainActivity.scheduleNextRepeat(this, id, phone, intervalMinutes, endHour, endMinute)
        }

        // ৩. ৫ সেকেন্ড পর এলার্ম বন্ধ করে কল করা
        callRunnable = Runnable {
            stopAlarm()
            makeCall(phone)
            finish()
        }
        handler.postDelayed(callRunnable!!, 5000L)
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

    private fun makeCall(phone: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            try {
                val callIntent = Intent(Intent.ACTION_CALL).apply {
                    data = Uri.parse("tel:$phone")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                startActivity(callIntent)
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
