package io.github.seanlmccullough.localwearable.alerts

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import io.github.seanlmccullough.localwearable.R

/** Shows a notification that opens [opens]. Returns false if the person doesn't allow them. */
@SuppressLint("MissingPermission") // Checked first.
internal fun Context.notify(
    channel: String,
    channelName: String,
    id: Int,
    title: String,
    text: String,
    opens: Intent,
): Boolean {
    val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    if (needsPermission && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
    val manager = getSystemService(NotificationManager::class.java)
    if (!manager.areNotificationsEnabled()) return false
    manager.createNotificationChannel(NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_DEFAULT))
    val notification =
        Notification
            .Builder(this, channel)
            .setSmallIcon(R.drawable.ic_ring)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(PendingIntent.getActivity(this, id, opens, PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)
            // Hides the text on a locked phone if the person chose to hide private content.
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build()
    manager.notify(id, notification)
    return true
}
