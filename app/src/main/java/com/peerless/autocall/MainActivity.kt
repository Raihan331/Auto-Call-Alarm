package com.peerless.autocall

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var etPhoneNumber: EditText
    private lateinit var btnPickTime: Button
    private lateinit var etInterval: EditText
    private lateinit var btnAddSchedule: Button
    private lateinit var btnStopAlarm: Button
    private lateinit var lvSchedules: ListView

    private var selectedHour = -1
    private var selectedMinute = -1
    private val scheduleList = mutableListOf<ScheduleItem>()
    private lateinit var adapter: ScheduleAdapter

    companion object {
        private const val PREFS_NAME = "AutoCallPrefs"
        private const val KEY_SCHEDULES = "schedules_list"

        fun saveSchedules(context: Context, list: List<ScheduleItem>) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val json = Gson().toJson(list)
            prefs.edit().putString(KEY_SCHEDULES, json).apply()
        }

        fun loadSchedules(context: Context): MutableList<ScheduleItem> {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val json = prefs.getString(KEY_SCHEDULES, null) ?: return mutableListOf()
            val type = object : TypeToken<MutableList<ScheduleItem>>() {}.type
            return Gson().fromJson(json, type)
        }

        fun scheduleAlarm(context: Context, item: ScheduleItem) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, CallReceiver::class.java).apply {
                putExtra("ID", item.id)
                putExtra("PHONE", item.phoneNumber)
                putExtra("INTERVAL", item.intervalMinutes)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                item.id,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val calendar = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, item.hour)
                set(Calendar.MINUTE, item.minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pendingIntent)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pendingIntent)
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pendingIntent)
            }
        }

        fun cancelAlarm(context: Context, id: Int) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, CallReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                id,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.cancel(pendingIntent)
        }

        fun rescheduleAll(context: Context) {
            val list = loadSchedules(context)
            for (item in list) {
                scheduleAlarm(context, item)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etPhoneNumber = findViewById(R.id.etPhoneNumber)
        btnPickTime = findViewById(R.id.btnPickTime)
        etInterval = findViewById(R.id.etInterval)
        btnAddSchedule = findViewById(R.id.btnAddSchedule)
        btnStopAlarm = findViewById(R.id.btnStopAlarm)
        lvSchedules = findViewById(R.id.lvSchedules)

        checkAndRequestPermissions()

        scheduleList.addAll(loadSchedules(this))
        adapter = ScheduleAdapter()
        lvSchedules.adapter = adapter

        btnPickTime.setOnClickListener {
            val cal = Calendar.getInstance()
            TimePickerDialog(this, { _, hourOfDay, minute ->
                selectedHour = hourOfDay
                selectedMinute = minute
                btnPickTime.text = formatTime(hourOfDay, minute)
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show()
        }

        btnAddSchedule.setOnClickListener {
            val phone = etPhoneNumber.text.toString().trim()
            if (phone.isEmpty()) {
                Toast.makeText(this, "দয়া করে ফোন নাম্বার লিখুন", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (selectedHour == -1 || selectedMinute == -1) {
                Toast.makeText(this, "দয়া করে সময় বাছাই করুন", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val intervalStr = etInterval.text.toString().trim()
            val interval = if (intervalStr.isEmpty()) 0 else intervalStr.toIntOrNull() ?: 0
            val id = (System.currentTimeMillis() % 100000).toInt()

            val newItem = ScheduleItem(id, phone, selectedHour, selectedMinute, interval)
            scheduleList.add(newItem)
            saveSchedules(this, scheduleList)
            scheduleAlarm(this, newItem)
            adapter.notifyDataSetChanged()

            // ইনপুট রিসেট
            selectedHour = -1
            selectedMinute = -1
            btnPickTime.text = "সময় বাছাই করুন"
            etInterval.text.clear()
            Toast.makeText(this, "শিডিউল সেট হয়েছে!", Toast.LENGTH_SHORT).show()
        }

        btnStopAlarm.setOnClickListener {
            CallReceiver.stopAlarm()
            btnStopAlarm.visibility = View.GONE
            Toast.makeText(this, "এলার্ম বন্ধ করা হয়েছে", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (CallReceiver.activeRingtone?.isPlaying == true) {
            btnStopAlarm.visibility = View.VISIBLE
        } else {
            btnStopAlarm.visibility = View.GONE
        }
    }

    private fun checkAndRequestPermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CALL_PHONE), 101)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "ব্যাকগ্রাউন্ড থেকে অটো কল করার জন্য 'Appear on top' অনুমতি দিন", Toast.LENGTH_LONG).show()
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(intent)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!alarmManager.canScheduleExactAlarms()) {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                startActivity(intent)
            }
        }
    }

    private fun formatTime(hour: Int, minute: Int): String {
        val amPm = if (hour >= 12) "PM" else "AM"
        val h = if (hour % 12 == 0) 12 else hour % 12
        return String.format(Locale.getDefault(), "%02d:%02d %s", h, minute, amPm)
    }

    inner class ScheduleAdapter : BaseAdapter() {
        override fun getCount(): Int = scheduleList.size
        override fun getItem(position: Int): Any = scheduleList[position]
        override fun getItemId(position: Int): Long = scheduleList[position].id.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: LayoutInflater.from(this@MainActivity).inflate(R.layout.item_schedule, parent, false)
            val item = scheduleList[position]

            val tvPhone = view.findViewById<TextView>(R.id.tvItemPhone)
            val tvDetails = view.findViewById<TextView>(R.id.tvItemDetails)
            val btnDelete = view.findViewById<Button>(R.id.btnDeleteItem)

            tvPhone.text = item.phoneNumber
            val repeatText = if (item.intervalMinutes > 0) "প্রতি ${item.intervalMinutes} মিনিট পর পর" else "শুধু ১ বার"
            tvDetails.text = "সময়: ${formatTime(item.hour, item.minute)} | $repeatText"

            btnDelete.setOnClickListener {
                cancelAlarm(this@MainActivity, item.id)
                scheduleList.removeAt(position)
                saveSchedules(this@MainActivity, scheduleList)
                notifyDataSetChanged()
                Toast.makeText(this@MainActivity, "শিডিউল মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
            }

            return view
        }
    }
}
