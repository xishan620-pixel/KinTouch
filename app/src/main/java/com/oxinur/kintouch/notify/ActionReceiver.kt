package com.oxinur.kintouch.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.oxinur.kintouch.data.Repository

/**
 * Fired when a "Called {name}" button on the notification is tapped.
 * Records the call and refreshes the notification — clearing it once everyone
 * for today has been handled.
 */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val personId = intent.getStringExtra(Notifier.EXTRA_PERSON_ID) ?: return
        Repository.get(context).markCalled(personId)
        Notifier.showForToday(context)   // re-renders or clears the notification
    }
}
