package com.peerless.autocall

data class ScheduleItem(
    val id: Int,
    val phoneNumber: String,
    val hour: Int,
    val minute: Int,
    val intervalMinutes: Int // 0 হলে শুধু একবার কল হবে, নাহলে প্রতি X মিনিট পর পর কল হবে
)
