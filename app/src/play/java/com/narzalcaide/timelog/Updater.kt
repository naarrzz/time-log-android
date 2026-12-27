package com.narzalcaide.timelog

/** Play Store version: Google Play does the updates, so there is nothing to check or install here. */
@Suppress("UNUSED_PARAMETER")
object Updater {
    const val AVAILABLE = false
    fun opened() = Unit
    fun checkInBackground(activity: MainActivity) = Unit
    fun checkNow(activity: MainActivity) = Unit
}
