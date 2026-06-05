package com.oxinur.kintouch.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Fired by the daily alarm. Posts today's reminder, then arms tomorrow's alarm.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifier.showForToday(context)
        AlarmScheduler.schedule(context)   // re-arm for the next day
    }
}
