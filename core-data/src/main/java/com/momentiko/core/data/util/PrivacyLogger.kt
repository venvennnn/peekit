package com.momentiko.core.data.util

import android.util.Log

/**
 * Privacy-safe logger.
 * Release builds MUST never log transcripts, on-screen text, search terms, or file names.
 */
object PrivacyLogger {
    private const val TAG = "Momentiko"

    fun d(isDebug: Boolean, message: () -> String) {
        if (isDebug) {
            runCatching { Log.d(TAG, message()) }
        }
    }

    fun w(isDebug: Boolean, message: () -> String, throwable: Throwable? = null) {
        if (isDebug) {
            runCatching { Log.w(TAG, message(), throwable) }
        }
    }

    fun e(message: String, code: String) {
        // Only logs non-sensitive static messages and error codes.
        runCatching { Log.e(TAG, "$message [code=$code]") }
    }
}
