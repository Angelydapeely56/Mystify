package io.github.angelydapeely56.mystify.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat as MediaNotificationCompat
import androidx.media.session.MediaButtonReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL

class PlaybackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var mediaSession: MediaSessionCompat
    private lateinit var notifManager: NotificationManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var pollJob: Job? = null

    private var lastArtUrl: String = ""
    private var lastArtBitmap: Bitmap? = null
    private var lastNotifKey: String = ""

    companion object {
        const val CHANNEL_ID = "mystify_playback"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "io.github.angelydapeely56.mystify.android.START"
        const val ACTION_TOGGLE = "io.github.angelydapeely56.mystify.android.TOGGLE"
        const val ACTION_NEXT = "io.github.angelydapeely56.mystify.android.NEXT"
        const val ACTION_PREV = "io.github.angelydapeely56.mystify.android.PREV"
        const val ACTION_STOP = "io.github.angelydapeely56.mystify.android.STOP"

        fun ensureRunning(context: Context) {
            val intent = Intent(context, PlaybackService::class.java).apply { action = ACTION_START }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        MystifyCore.ensureInit(this)
        notifManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createChannel()

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mystify::PlaybackWakeLock")

        mediaSession = MediaSessionCompat(this, "MystifyMediaSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    MystifyCore.setPaused(false)
                }

                override fun onPause() {
                    MystifyCore.setPaused(true)
                }

                override fun onSkipToNext() {
                    MystifyCore.next()
                }

                override fun onSkipToPrevious() {
                    MystifyCore.prev()
                }

                override fun onSeekTo(pos: Long) {
                    MystifyCore.seekMs(pos)
                }

                override fun onStop() {
                    MystifyCore.setPaused(true)
                    stopSelf()
                }
            })
            isActive = true
        }

        startForeground(NOTIFICATION_ID, buildNotification(PlaybackState()))
        startPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        MediaButtonReceiver.handleIntent(mediaSession, intent)
        when (intent?.action) {
            ACTION_TOGGLE -> MystifyCore.togglePause()
            ACTION_NEXT -> MystifyCore.next()
            ACTION_PREV -> MystifyCore.prev()
            ACTION_STOP -> {
                MystifyCore.setPaused(true)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                val state = try {
                    MystifyCore.getPlaybackState()
                } catch (_: Throwable) {
                    PlaybackState()
                }
                manageWakeLock(state.playing)
                if (state.artUrl.isNotEmpty() && state.artUrl != lastArtUrl) {
                    lastArtUrl = state.artUrl
                    lastArtBitmap = loadBitmap(state.artUrl)
                } else if (state.artUrl.isEmpty()) {
                    lastArtUrl = ""
                    lastArtBitmap = null
                }
                updateMediaSession(state)
                val notifKey = "${state.uri}|${state.playing}|${state.loading}|${lastArtUrl}"
                if (notifKey != lastNotifKey) {
                    lastNotifKey = notifKey
                    notifManager.notify(NOTIFICATION_ID, buildNotification(state))
                }
                delay(500)
            }
        }
    }

    private fun manageWakeLock(playing: Boolean) {
        val wl = wakeLock ?: return
        try {
            if (playing && !wl.isHeld) {
                wl.acquire(60 * 60 * 1000L)
            } else if (!playing && wl.isHeld) {
                wl.release()
            }
        } catch (_: Throwable) {
        }
    }

    private fun updateMediaSession(state: PlaybackState) {
        val pbState = when {
            state.loading -> PlaybackStateCompat.STATE_BUFFERING
            state.playing -> PlaybackStateCompat.STATE_PLAYING
            state.hasTrack -> PlaybackStateCompat.STATE_PAUSED
            else -> PlaybackStateCompat.STATE_NONE
        }
        val actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_SEEK_TO or
            PlaybackStateCompat.ACTION_STOP

        mediaSession.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(pbState, state.positionMs, if (state.playing) 1.0f else 0.0f)
                .build()
        )

        if (state.hasTrack) {
            mediaSession.setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, state.title)
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, state.artist)
                    .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, state.album)
                    .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, state.durationMs)
                    .apply {
                        lastArtBitmap?.let { putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, it) }
                    }
                    .build()
            )
        }
    }

    private fun buildNotification(state: PlaybackState): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val prevIntent = serviceIntent(ACTION_PREV, 1)
        val toggleIntent = serviceIntent(ACTION_TOGGLE, 2)
        val nextIntent = serviceIntent(ACTION_NEXT, 3)

        val playPauseIcon = if (state.playing) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val playPauseLabel = if (state.playing) "Pause" else "Play"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mystify)
            .setLargeIcon(lastArtBitmap)
            .setContentTitle(if (state.hasTrack) state.title else "Mystify")
            .setContentText(
                when {
                    state.loading -> "Loading..."
                    state.hasTrack -> state.artist
                    else -> "Ready to play"
                }
            )
            .setContentIntent(openIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(state.playing)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_previous, "Previous", prevIntent)
            .addAction(playPauseIcon, playPauseLabel, toggleIntent)
            .addAction(android.R.drawable.ic_media_next, "Next", nextIntent)
            .setStyle(
                MediaNotificationCompat.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun serviceIntent(action: String, code: Int): PendingIntent {
        val intent = Intent(this, PlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            code,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Mystify Playback",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
            }
            notifManager.createNotificationChannel(channel)
        }
    }

    private fun loadBitmap(url: String): Bitmap? {
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
            }
            conn.inputStream.use { BitmapFactory.decodeStream(it) }
        } catch (_: Throwable) {
            null
        }
    }

    override fun onDestroy() {
        pollJob?.cancel()
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        mediaSession.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
