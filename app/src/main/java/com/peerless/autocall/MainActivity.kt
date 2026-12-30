package com.peerless.autocall

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.SwitchCompat
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var etPhoneNumber: EditText
    private lateinit var btnPickStartTime: Button
    private lateinit var btnPickEndTime: Button
    private lateinit var etInterval: EditText
    private lateinit var btnAddSchedule: Button
    private lateinit var btnStopAlarm: Button
    private lateinit var btnMenu: ImageButton
    private lateinit var lvSchedules: ListView
    private lateinit var tvFooter: TextView

    private var selectedStartHour = -1
    private var selectedStartMinute = -1
    private var selectedEndHour = -1
    private var selectedEndMinute = -1
    private val scheduleList = mutableListOf<ScheduleItem>()
    private lateinit var adapter: ScheduleAdapter
    private var isAuthenticated = false
    private var isAuthInProgress = false

    private val ringtonePickerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (uri != null) {
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString("alarm_music_uri", uri.toString())
                    .apply()
                Toast.makeText(this, "এলার্মের মিউজিক পরিবর্তন হয়েছে!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "AutoCallPrefs"
        private const val KEY_SCHEDULES = "schedules_list_v2"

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
            if (!item.isEnabled) return
            try {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val intent = Intent(context, AlarmActivity::class.java).apply {
                    putExtra("ID", item.id)
                    putExtra("PHONE", item.phoneNumber)
                    putExtra("INTERVAL", item.intervalMinutes)
                    putExtra("END_HOUR", item.endHour)
                    putExtra("END_MINUTE", item.endMinute)
                }
                val pendingIntent = PendingIntent.getActivity(
                    context,
                    item.id,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val calendar = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, item.startHour)
                    set(Calendar.MINUTE, item.startMinute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (timeInMillis <= System.currentTimeMillis()) {
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                }

                val showIntent = Intent(context, MainActivity::class.java)
                val showPendingIntent = PendingIntent.getActivity(
                    context,
                    item.id,
                    showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val alarmClockInfo = AlarmManager.AlarmClockInfo(calendar.timeInMillis, showPendingIntent)
                alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
            } catch (e: Exception) {
                Toast.makeText(context, "অ্যালার্ম সেট এরর: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }

        fun scheduleNextRepeat(context: Context, id: Int, phone: String, intervalMinutes: Int, endHour: Int, endMinute: Int) {
            try {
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
                    val nextIntent = Intent(context, AlarmActivity::class.java).apply {
                        putExtra("ID", id)
                        putExtra("PHONE", phone)
                        putExtra("INTERVAL", intervalMinutes)
                        putExtra("END_HOUR", endHour)
                        putExtra("END_MINUTE", endMinute)
                    }
                    val pi = PendingIntent.getActivity(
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
            } catch (e: Exception) {
                Toast.makeText(context, "রিপিট এরর: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }

        fun cancelAlarm(context: Context, id: Int) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, AlarmActivity::class.java)
            val pendingIntent = PendingIntent.getActivity(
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
                if (item.isEnabled) {
                    scheduleAlarm(context, item)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isNight = prefs.getBoolean("night_mode", false)
        AppCompatDelegate.setDefaultNightMode(
            if (isNight) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )

        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etPhoneNumber = findViewById(R.id.etPhoneNumber)
        btnPickStartTime = findViewById(R.id.btnPickStartTime)
        btnPickEndTime = findViewById(R.id.btnPickEndTime)
        etInterval = findViewById(R.id.etInterval)
        btnAddSchedule = findViewById(R.id.btnAddSchedule)
        btnStopAlarm = findViewById(R.id.btnStopAlarm)
        btnMenu = findViewById(R.id.btnMenu)
        lvSchedules = findViewById(R.id.lvSchedules)
        tvFooter = findViewById(R.id.tvFooter)

        tvFooter.text = "Build by PEERLESS"

        btnMenu.setOnClickListener { view ->
            val popup = PopupMenu(this, view)
            popup.menu.add(0, 1, 0, "সেটিংস (Settings)")
            popup.menu.add(0, 2, 1, "এবাউট (About)")
            popup.setOnMenuItemClickListener { menuItem ->
                when (menuItem.itemId) {
                    1 -> showSettingsDialog()
                    2 -> showAboutDialog()
                }
                true
            }
            popup.show()
        }

        checkAndRequestPermissions()

        scheduleList.addAll(loadSchedules(this))
        adapter = ScheduleAdapter()
        lvSchedules.adapter = adapter

        btnPickStartTime.setOnClickListener {
            val cal = Calendar.getInstance()
            TimePickerDialog(this, { _, hourOfDay, minute ->
                selectedStartHour = hourOfDay
                selectedStartMinute = minute
                btnPickStartTime.text = "শুরু: ${formatTime(hourOfDay, minute)}"
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show()
        }

        btnPickEndTime.setOnClickListener {
            val cal = Calendar.getInstance()
            TimePickerDialog(this, { _, hourOfDay, minute ->
                selectedEndHour = hourOfDay
                selectedEndMinute = minute
                btnPickEndTime.text = "শেষ: ${formatTime(hourOfDay, minute)}"
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show()
        }

        btnAddSchedule.setOnClickListener {
            val phone = etPhoneNumber.text.toString().trim()
            if (phone.isEmpty()) {
                Toast.makeText(this, "দয়া করে ফোন নাম্বার লিখুন", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (selectedStartHour == -1 || selectedStartMinute == -1) {
                Toast.makeText(this, "দয়া করে শুরুর সময় বাছাই করুন", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val intervalStr = etInterval.text.toString().trim()
            val interval = if (intervalStr.isEmpty()) 0 else intervalStr.toIntOrNull() ?: 0
            val id = (System.currentTimeMillis() % 100000).toInt()

            val newItem = ScheduleItem(
                id, phone,
                selectedStartHour, selectedStartMinute,
                selectedEndHour, selectedEndMinute,
                interval,
                true
            )
            scheduleList.add(newItem)
            saveSchedules(this, scheduleList)
            scheduleAlarm(this, newItem)
            adapter.notifyDataSetChanged()

            selectedStartHour = -1
            selectedStartMinute = -1
            selectedEndHour = -1
            selectedEndMinute = -1
            btnPickStartTime.text = "শুরুর সময়"
            btnPickEndTime.text = "শেষের সময়"
            etInterval.text.clear()
            Toast.makeText(this, "শিডিউল সেট হয়েছে!", Toast.LENGTH_SHORT).show()
        }

        btnStopAlarm.setOnClickListener {
            CallReceiver.stopSound()
            btnStopAlarm.visibility = View.GONE
            Toast.makeText(this, "এলার্ম বন্ধ করা হয়েছে", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showEditScheduleDialog(position: Int) {
        val item = scheduleList[position]
        var editStartH = item.startHour
        var editStartM = item.startMinute
        var editEndH = item.endHour
        var editEndM = item.endMinute

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 40, 50, 20)
        }

        val etPhone = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_PHONE
            hint = "ফোন নাম্বার"
            setText(item.phoneNumber)
        }

        val btnStart = Button(this).apply {
            text = "শুরু: ${formatTime(editStartH, editStartM)}"
            setOnClickListener {
                TimePickerDialog(this@MainActivity, { _, h, m ->
                    editStartH = h
                    editStartM = m
                    text = "শুরু: ${formatTime(h, m)}"
                }, editStartH, editStartM, false).show()
            }
        }

        val btnEnd = Button(this).apply {
            text = if (editEndH != -1 && editEndM != -1) "শেষ: ${formatTime(editEndH, editEndM)}" else "শেষের সময় (ঐচ্ছিক)"
            setOnClickListener {
                val initH = if (editEndH != -1) editEndH else editStartH
                val initM = if (editEndM != -1) editEndM else editStartM
                TimePickerDialog(this@MainActivity, { _, h, m ->
                    editEndH = h
                    editEndM = m
                    text = "শেষ: ${formatTime(h, m)}"
                }, initH, initM, false).show()
            }
        }

        val etEditInterval = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "কত মিনিট পর পর? (0 বা খালি = ১ বার)"
            setText(if (item.intervalMinutes > 0) item.intervalMinutes.toString() else "")
        }

        layout.addView(etPhone)
        layout.addView(btnStart)
        layout.addView(btnEnd)
        layout.addView(etEditInterval)

        AlertDialog.Builder(this)
            .setTitle("শিডিউল ইডিট করুন")
            .setView(layout)
            .setPositiveButton("সেভ করুন") { _, _ ->
                val newPhone = etPhone.text.toString().trim()
                if (newPhone.isEmpty()) {
                    Toast.makeText(this, "ফোন নাম্বার খালি রাখা যাবে না", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val newInterval = etEditInterval.text.toString().trim().toIntOrNull() ?: 0

                cancelAlarm(this, item.id)

                item.phoneNumber = newPhone
                item.startHour = editStartH
                item.startMinute = editStartM
                item.endHour = editEndH
                item.endMinute = editEndM
                item.intervalMinutes = newInterval

                saveSchedules(this, scheduleList)
                if (item.isEnabled) {
                    scheduleAlarm(this, item)
                }
                adapter.notifyDataSetChanged()
                Toast.makeText(this, "শিডিউল আপডেট হয়েছে!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    private fun showSettingsDialog() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 40, 50, 20)
        }

        val swNight = SwitchCompat(this).apply {
            text = "নাইট মোড"
            isChecked = prefs.getBoolean("night_mode", false)
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("night_mode", isChecked).apply()
                AppCompatDelegate.setDefaultNightMode(
                    if (isChecked) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
                )
            }
        }

        val swLock = SwitchCompat(this).apply {
            text = "অ্যাপ লক (Biometric/PIN)"
            isChecked = prefs.getBoolean("app_lock", false)
            setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    val bm = BiometricManager.from(this@MainActivity)
                    val canAuth = bm.canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                    if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) {
                        prefs.edit().putBoolean("app_lock", true).apply()
                        Toast.makeText(this@MainActivity, "অ্যাপ লক চালু হয়েছে", Toast.LENGTH_SHORT).show()
                    } else {
                        this.isChecked = false
                        prefs.edit().putBoolean("app_lock", false).apply()
                        Toast.makeText(this@MainActivity, "আপনার ফোনে কোনো লক সেট করা নেই!", Toast.LENGTH_LONG).show()
                    }
                } else {
                    prefs.edit().putBoolean("app_lock", false).apply()
                    Toast.makeText(this@MainActivity, "অ্যাপ লক বন্ধ করা হয়েছে", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val swAlarmEnabled = SwitchCompat(this).apply {
            text = "কল যাওয়ার আগে এলার্ম বাজবে"
            isChecked = prefs.getBoolean("alarm_enabled", true)
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("alarm_enabled", isChecked).apply()
            }
        }

        val swForeground = SwitchCompat(this).apply {
            text = "ফোরগ্রাউন্ডে স্ক্রিন দেখাবে (বন্ধ = ব্যাকগ্রাউন্ড)"
            isChecked = prefs.getBoolean("run_in_foreground", true)
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("run_in_foreground", isChecked).apply()
            }
        }

        val tvDurationLabel = TextView(this).apply {
            text = "\nএলার্ম কত সেকেন্ড বাজার পর কল যাবে:"
            textSize = 14f
        }

        val etDuration = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.getInt("alarm_duration_sec", 5).toString())
            hint = "সেকেন্ড (যেমন: 5)"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val sec = s?.toString()?.trim()?.toIntOrNull()
                    if (sec != null && sec >= 1) {
                        prefs.edit().putInt("alarm_duration_sec", sec).apply()
                    }
                }
            })
        }

        val btnMusicSettings = Button(this).apply {
            text = "এলার্মের মিউজিক সেট করুন"
            setBackgroundColor(0xFF00897B.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 24
            }
            layoutParams = params
            setOnClickListener {
                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "এলার্মের মিউজিক বাছাই করুন")
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                }
                ringtonePickerLauncher.launch(intent)
            }
        }

        layout.addView(swNight)
        layout.addView(swLock)
        layout.addView(swAlarmEnabled)
        layout.addView(swForeground)
        layout.addView(tvDurationLabel)
        layout.addView(etDuration)
        layout.addView(btnMusicSettings)

        AlertDialog.Builder(this)
            .setTitle("সেটিংস")
            .setView(layout)
            .setPositiveButton("বন্ধ করুন", null)
            .show()
    }

    private fun showAboutDialog() {
        val vName = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) {
            "2.0"
        }
        AlertDialog.Builder(this)
            .setTitle("About")
            .setMessage("Version: v$vName")
            .setPositiveButton("ঠিক আছে", null)
            .show()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && CallReceiver.mediaPlayer?.isPlaying == true) {
            CallReceiver.stopSound()
            btnStopAlarm.visibility = View.GONE
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        btnStopAlarm.visibility = if (CallReceiver.mediaPlayer?.isPlaying == true) View.VISIBLE else View.GONE

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isLockEnabled = prefs.getBoolean("app_lock", false)
        if (isLockEnabled && !isAuthenticated && !isAuthInProgress) {
            isAuthInProgress = true
            authenticateUser()
        }
    }

    override fun onStop() {
        super.onStop()
        isAuthenticated = false
    }

    private fun authenticateUser() {
        val executor = ContextCompat.getMainExecutor(this)
        val biometricPrompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                isAuthenticated = true
                isAuthInProgress = false
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                isAuthInProgress = false
                finish()
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                isAuthInProgress = false
            }
        })
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Schedule Call লক করা")
            .setSubtitle("অ্যাপে প্রবেশ করতে ফোনের লক দিন")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        biometricPrompt.authenticate(promptInfo)
    }

    private fun checkAndRequestPermissions() {
        val permissionsNeeded = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            permissionsNeeded.add(Manifest.permission.CALL_PHONE)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            permissionsNeeded.add(Manifest.permission.READ_PHONE_STATE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionsNeeded.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (permissionsNeeded.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, permissionsNeeded.toTypedArray(), 101)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(intent)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            }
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
            val btnItemMenu = view.findViewById<ImageButton>(R.id.btnItemMenu)

            tvPhone.text = item.phoneNumber
            val startText = formatTime(item.startHour, item.startMinute)
            val endText = if (item.endHour != -1 && item.endMinute != -1) " - ${formatTime(item.endHour, item.endMinute)}" else ""
            val repeatText = if (item.intervalMinutes > 0) "প্রতি ${item.intervalMinutes} মিনিট পর" else "শুধু ১ বার"
            val statusText = if (item.isEnabled) "" else " • [বন্ধ আছে]"
            tvDetails.text = "$startText$endText | $repeatText$statusText"

            // বন্ধ থাকলে আইটেমটি হালকা (ফেইড) দেখাবে
            view.alpha = if (item.isEnabled) 1.0f else 0.55f

            btnItemMenu.setOnClickListener { anchor ->
                val popup = PopupMenu(this@MainActivity, anchor)
                popup.menu.add(0, 1, 0, "ইডিট")
                popup.menu.add(0, 2, 1, if (item.isEnabled) "বন্ধ" else "চালু")
                popup.menu.add(0, 3, 2, "ডিলিট")

                popup.setOnMenuItemClickListener { menuItem ->
                    when (menuItem.itemId) {
                        1 -> showEditScheduleDialog(position)
                        2 -> {
                            item.isEnabled = !item.isEnabled
                            if (item.isEnabled) {
                                scheduleAlarm(this@MainActivity, item)
                                Toast.makeText(this@MainActivity, "শিডিউল চালু হয়েছে", Toast.LENGTH_SHORT).show()
                            } else {
                                cancelAlarm(this@MainActivity, item.id)
                                Toast.makeText(this@MainActivity, "শিডিউল বন্ধ করা হয়েছে", Toast.LENGTH_SHORT).show()
                            }
                            saveSchedules(this@MainActivity, scheduleList)
                            notifyDataSetChanged()
                        }
                        3 -> {
                            cancelAlarm(this@MainActivity, item.id)
                            scheduleList.removeAt(position)
                            saveSchedules(this@MainActivity, scheduleList)
                            notifyDataSetChanged()
                            Toast.makeText(this@MainActivity, "শিডিউল মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
                        }
                    }
                    true
                }
                popup.show()
            }

            return view
        }
    }
}
