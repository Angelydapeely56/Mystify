package com.mystify.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.mystify.android.MainActivity
import com.mystify.android.R
import java.security.SecureRandom
import java.util.Base64

enum class WidgetCommand {
    PLAY_PAUSE,
    NEXT,
    PREVIOUS
}

object MystifyWidgetBridge {
    const val ACTION_PLAY_PAUSE = "com.mystify.android.widget.ACTION_PLAY_PAUSE"
    const val ACTION_NEXT = "com.mystify.android.widget.ACTION_NEXT"
    const val ACTION_PREVIOUS = "com.mystify.android.widget.ACTION_PREVIOUS"

    private const val EXTRA_NONCE = "com.mystify.android.widget.EXTRA_NONCE"
    private const val PREFS_NAME = "mystify_widget_state"
    private const val KEY_TITLE = "title"
    private const val KEY_SUBTITLE = "subtitle"
    private const val KEY_PLAYING = "is_playing"

    // Process-private nonce prevents external apps from spoofing widget playback broadcasts.
    private val processNonce: String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(24).also { SecureRandom().nextBytes(it) })

    @Volatile
    var commandListener: ((WidgetCommand) -> Unit)? = null

    fun verifyNonce(intent: Intent?): Boolean {
        val provided = intent?.getStringExtra(EXTRA_NONCE) ?: return false
        return provided.length == processNonce.length &&
            java.security.MessageDigest.isEqual(
                provided.toByteArray(Charsets.UTF_8),
                processNonce.toByteArray(Charsets.UTF_8)
            )
    }

    fun saveAndUpdate(
        context: Context,
        title: String,
        subtitle: String,
        isPlaying: Boolean
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TITLE, title)
            .putString(KEY_SUBTITLE, subtitle)
            .putBoolean(KEY_PLAYING, isPlaying)
            .apply()
        updateAll(context)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
        updateAll(context)
    }

    fun updateAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val component = ComponentName(context, MystifyWidgetProvider::class.java)
        val ids = manager.getAppWidgetIds(component)
        if (ids.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val title = prefs.getString(KEY_TITLE, null).orEmpty()
            .ifBlank { context.getString(R.string.app_name) }
        val subtitle = prefs.getString(KEY_SUBTITLE, null).orEmpty()
            .ifBlank { context.getString(R.string.widget_idle_subtitle) }
        val isPlaying = prefs.getBoolean(KEY_PLAYING, false)
        ids.forEach { widgetId ->
            manager.updateAppWidget(
                widgetId,
                buildRemoteViews(context, title, subtitle, isPlaying)
            )
        }
    }

    private fun actionPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MystifyWidgetProvider::class.java)
            .setAction(action)
            .putExtra(EXTRA_NONCE, processNonce)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildRemoteViews(
        context: Context,
        title: String,
        subtitle: String,
        isPlaying: Boolean
    ): RemoteViews {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return RemoteViews(context.packageName, R.layout.widget_mystify).apply {
            setTextViewText(R.id.widget_title, title)
            setTextViewText(R.id.widget_subtitle, subtitle)
            setImageViewResource(
                R.id.widget_play_pause,
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            setContentDescription(
                R.id.widget_play_pause,
                context.getString(if (isPlaying) R.string.cd_pause else R.string.cd_play)
            )
            setOnClickPendingIntent(R.id.widget_meta, openAppPending)
            setOnClickPendingIntent(R.id.widget_prev, actionPendingIntent(context, ACTION_PREVIOUS, 1))
            setOnClickPendingIntent(R.id.widget_play_pause, actionPendingIntent(context, ACTION_PLAY_PAUSE, 2))
            setOnClickPendingIntent(R.id.widget_next, actionPendingIntent(context, ACTION_NEXT, 3))
        }
    }
}

class MystifyWidgetProvider : AppWidgetProvider() {
    companion object {
        fun refresh(context: Context) {
            MystifyWidgetBridge.updateAll(context)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        MystifyWidgetBridge.updateAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val command = when (intent.action) {
            MystifyWidgetBridge.ACTION_PLAY_PAUSE -> WidgetCommand.PLAY_PAUSE
            MystifyWidgetBridge.ACTION_NEXT -> WidgetCommand.NEXT
            MystifyWidgetBridge.ACTION_PREVIOUS -> WidgetCommand.PREVIOUS
            else -> return
        }
        val listener = MystifyWidgetBridge.commandListener
        if (listener != null && MystifyWidgetBridge.verifyNonce(intent)) {
            listener(command)
        } else {
            val launch = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            context.startActivity(launch)
        }
    }
}
