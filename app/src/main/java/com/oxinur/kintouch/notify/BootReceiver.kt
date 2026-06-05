package com.oxinur.kintouch.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Re-arms the daily alarm after the phone reboots (alarms are cleared on boot). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            AlarmScheduler.schedule(context)
        }
    }
}
