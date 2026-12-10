package com.sexeducation.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.Html
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Background worker: downloads the public channel feed, compares the newest
 * post id with the last one the user saw, and posts a notification if there
 * is something new.
 */
class NewPostWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        val feed = ChannelRepository().fetchFeed()
        val posts = feed.posts
        val newestId = posts.maxOfOrNull { it.id }

        if (newestId != null) {
            val lastSeen = Tracker.lastSeenId(applicationContext)
            val fresh = if (lastSeen >= 0) posts.filter { it.id > lastSeen } else emptyList()
            if (fresh.isNotEmpty()) {
                notifyUser(fresh)
            }
            Tracker.updateLastSeenId(applicationContext, newestId)
        }
        Result.success()
    } catch (e: Exception) {
        // Likely offline / temporary network error - try again later.
        Result.retry()
    }

    @SuppressLint("MissingPermission")
    private fun notifyUser(fresh: List<Post>) {
        val context = applicationContext

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            context.getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = context.getString(R.string.notif_channel_desc) }
        nm.createNotificationChannel(channel)

        val title = if (fresh.size == 1) {
            context.getString(R.string.notif_new_post)
        } else {
            context.getString(R.string.notif_new_posts, fresh.size)
        }

        val snippet = fresh.first().textHtml?.let { html ->
            runCatching { Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString() }
                .getOrNull()
                ?.trim()
                ?.take(140)
                ?.let { if (it.length == 140) "$it…" else it }
        }

        val body = snippet ?: context.getString(R.string.notif_tap_to_open)

        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_heart)
            .setColor(ContextCompat.getColor(context, R.color.md_primary))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // Notifications disabled - nothing to do.
        }
    }

    companion object {
        const val UNIQUE_NAME = "new_post_checks"
        private const val NOTIFICATION_CHANNEL_ID = "new_posts"
        private const val NOTIFICATION_ID = 1001
    }
}
