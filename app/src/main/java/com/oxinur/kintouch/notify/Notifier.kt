package com.oxinur.kintouch.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.oxinur.kintouch.MainActivity
import com.oxinur.kintouch.R
import com.oxinur.kintouch.data.DailyPlan
import com.oxinur.kintouch.data.Repository
import com.oxinur.kintouch.logic.Scheduler

/**
 * Builds today's plan and turns it into a notification with a "Called" button
 * per person. Once everyone in the plan is marked called, the notification is
 * cleared for the day.
 */
object Notifier {

    private const val CHANNEL_ID = "daily_reminder"
    private const val NOTIFICATION_ID = 1001
    const val EXTRA_PERSON_ID = "person_id"

    fun ensureChannel(context: Context) {
        val mgr = context.getSystemService(NotificationManager::class.java)
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            mgr.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Daily call reminder",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = "Reminds you who to call today" }
            )
        }
    }

    /**
     * Returns the plan for today, computing & saving a fresh one if none exists
     * yet (or the stored one is from a previous day). This is what makes a missed
     * day roll forward: the new plan is recomputed from your call history.
     */
    fun planForToday(context: Context): DailyPlan {
        val repo = Repository.get(context)
        val today = Repository.today()
        val existing = repo.dailyPlan()
        // Only reuse today's plan if it actually has people assigned. If it was computed
        // before any people were added it will be empty — recompute so new people are included.
        if (existing != null && existing.epochDay == today && existing.personIds.isNotEmpty()) return existing

        val due = Scheduler.dueList(repo.people, repo.sections, repo.calls, today)
        val picks = Scheduler.pickForToday(due)
        val plan = DailyPlan(today, picks.map { it.id }, doneIds = emptySet())
        repo.saveDailyPlan(plan)
        return plan
    }

    /** Build today's plan and post (or clear) the notification accordingly. */
    fun showForToday(context: Context) {
        ensureChannel(context)
        val repo = Repository.get(context)
        val plan = planForToday(context)

        val pending = plan.personIds.filter { it !in plan.doneIds }
        val nm = NotificationManagerCompat.from(context)

        if (pending.isEmpty()) {
            nm.cancel(NOTIFICATION_ID)   // nothing (or nothing left) to call today
            return
        }

        val names = pending.mapNotNull { id -> repo.people.firstOrNull { it.id == id }?.name }
        val title = if (names.size == 1) "Call ${names.first()} today"
                    else "Call ${names.size} relatives today"
        val body = names.joinToString(", ")

        val openIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openIntent)
            .setAutoCancel(false)
            .setOngoing(true)

        // If exactly one person is due and they have a photo, show it as the large icon.
        if (pending.size == 1) {
            repo.people.firstOrNull { it.id == pending.first() }?.photoPath
                ?.let { path -> runCatching { android.graphics.BitmapFactory.decodeFile(path) }.getOrNull() }
                ?.let { bmp -> builder.setLargeIcon(bmp) }
        }

        // One "Called" button per pending person (Android shows up to 3).
        for (id in pending.take(Scheduler.MAX_PER_DAY)) {
            val person = repo.people.firstOrNull { it.id == id } ?: continue
            val action = PendingIntent.getBroadcast(
                context,
                id.hashCode(),
                Intent(context, ActionReceiver::class.java).putExtra(EXTRA_PERSON_ID, id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(R.drawable.ic_notification, "✓ Called ${person.name}", action)
        }

        try {
            nm.notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted yet; user can enable it in-app.
        }
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}
