package com.oxinur.kintouch.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.oxinur.kintouch.data.Repository
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Arms a daily exact alarm at the user's chosen time. The alarm fires
 * [ReminderReceiver], which posts the notification and re-arms itself for the
 * next day.
 */
object AlarmScheduler {

    private const val REQUEST_CODE = 2001

    fun schedule(context: Context) {
        val s = Repository.get(context).settings
        val mgr = context.getSystemService(AlarmManager::class.java)

        val now = LocalDateTime.now()
        var next = LocalDateTime.of(LocalDate.now(), LocalTime.of(s.hour, s.minute))
        if (!next.isAfter(now)) next = next.plusDays(1)   // already passed today -> tomorrow
        val triggerAt = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // Use an exact alarm when allowed; fall back to inexact so we never crash.
        // Below API 31 exact alarms need no special permission.
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || mgr.canScheduleExactAlarms()
        if (canExact) {
            mgr.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        } else {
            mgr.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }
}
