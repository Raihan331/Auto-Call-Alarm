package com.peerless.autocall

data class ScheduleItem(
    val id: Int,
    val phoneNumber: String,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    val intervalMinutes: Int // 0 হলে শুধু ১ বার কল হবে
)
