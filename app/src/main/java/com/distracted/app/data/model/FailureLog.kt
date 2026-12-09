package com.distracted.app.data.model

/**
 * Logged whenever the user hits a blocked app and taps "I accept I failed today".
 */
data class FailureLog(
    val id: Long = 0L,
    val packageName: String,
    val appLabel: String,
    val ruleName: String,
    val reason: String,
    val timestampMillis: Long,
    val dateIso: String
)
