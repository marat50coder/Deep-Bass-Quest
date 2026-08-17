package com.deepbassquest.deepbassquestgame.sonar

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import com.deepbassquest.deepbassquestgame.BuildConfig
import com.deepbassquest.deepbassquestgame.R
import com.deepbassquest.deepbassquestgame.atlas.RouteMode
import com.deepbassquest.deepbassquestgame.boot.HarborGate
import com.deepbassquest.deepbassquestgame.hold.StowStore
import com.deepbassquest.deepbassquestgame.keel.Beacon
import com.deepbassquest.deepbassquestgame.keel.UrlSieve
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL

/**
 * Firebase Messaging receiver for the deep-bass title.
 *
 * The channel id and its display label are drawn from [BuildConfig] so each
 * title carries its own values instead of a shared literal.
 *
 * Routing rules for the incoming payload:
 *  - A URL failing [UrlSieve] is treated as "no URL at all": a push tap must
 *    never open a page the app cannot recognise as content.
 *  - Warm URLs (deck alive) are handed to [SonarBus] and never persisted.
 *  - Cold URLs go into the store to be consumed once by the launcher.
 *  - A NATIVE install stays on the game: its notification carries no URL and
 *    the tap simply reopens the launcher. Flipping a NATIVE install into the
 *    web shell mid-life is a review problem, never a feature.
 *
 * The remote image (if any) is fetched on an IO scope so that the FCM
 * callback thread is not blocked by a slow host.
 */
class SonarService : FirebaseMessagingService() {

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        StowStore(applicationContext).fcmToken = token
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val payload = message.data
        val fallback = message.notification

        val heading = payload["title"] ?: fallback?.title ?: return
        val body = payload["body"] ?: fallback?.body ?: return

        val rawUrl = (payload["url"] ?: payload["link"] ?: "").trim()
        val remoteImage = payload["image"] ?: fallback?.imageUrl?.toString() ?: ""

        val urlAcceptable = rawUrl.isNotEmpty() && UrlSieve.admits(rawUrl)
        if (rawUrl.isNotEmpty() && !urlAcceptable) {
            Beacon.warn(TAG, "dropping payload url — not http(s); falling back to plain notification")
        }

        val store = StowStore(applicationContext)

        // Warm hand-off is STREAM-only. A NATIVE user stays native, no exceptions.
        if (urlAcceptable && store.mode == RouteMode.STREAM && SonarBus.warmSink != null) {
            val handedOver = runCatching { SonarBus.deliver(rawUrl) }.getOrDefault(false)
            if (handedOver) return
        }

        // Cold-stash is also STREAM-only. The launcher never sees the URL for a
        // NATIVE install, so it can never accidentally route on it.
        val stashUrl = if (urlAcceptable && store.mode != RouteMode.NATIVE) rawUrl else ""
        if (stashUrl.isNotEmpty()) store.coldPush = stashUrl

        bgScope.launch { emit(heading, body, stashUrl, remoteImage) }
    }

    override fun onDestroy() {
        bgScope.cancel()
        super.onDestroy()
    }

    /** Compose and post the notification; called on [bgScope]. */
    private suspend fun emit(
        heading: String,
        body: String,
        tapUrl: String,
        imageUrl: String
    ) {
        val ctx = applicationContext
        val notifier = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        prepareChannel(notifier)

        val pending = buildTapIntent(ctx, tapUrl)

        val builder = NotificationCompat.Builder(ctx, BuildConfig.CH_ID)
            .setSmallIcon(R.drawable.ic_notify_spark)
            .setContentTitle(heading)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        val artwork = if (imageUrl.isBlank()) null else grabBitmap(imageUrl)
        if (artwork != null) {
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(artwork)
                    .bigLargeIcon(null as Bitmap?)
            )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }

        withContext(Dispatchers.Main) { notifier.notify(nextId++, builder.build()) }
    }

    private fun buildTapIntent(ctx: Context, tapUrl: String): PendingIntent {
        val intent = Intent(ctx, HarborGate::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (tapUrl.isNotBlank()) putExtra(HarborGate.EXTRA_PUSH_URL, tapUrl)
            putExtra(HarborGate.EXTRA_FROM_PUSH, true)
        }
        return PendingIntent.getActivity(
            ctx,
            System.currentTimeMillis().toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private suspend fun grabBitmap(imageUrl: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val cx = URL(imageUrl).openConnection().apply {
                connectTimeout = 8_000
                readTimeout = 8_000
            }
            cx.getInputStream().use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    private fun prepareChannel(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (nm.getNotificationChannel(BuildConfig.CH_ID) != null) return
        val channel = NotificationChannel(
            BuildConfig.CH_ID,
            BuildConfig.CH_LABEL,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            enableLights(true)
            enableVibration(true)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "SonarService"

        @Volatile
        private var nextId = 2101
    }
}
