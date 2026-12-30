package com.peerless.autocall

data class ScheduleItem(
    val id: Int,
    var phoneNumber: String,
    var startHour: Int,
    var startMinute: Int,
    var endHour: Int = -1,
    var endMinute: Int = -1,
    var intervalMinutes: Int = 0,
    var isEnabled: Boolean = true
)
