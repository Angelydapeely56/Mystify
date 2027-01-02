package com.mystify.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Foreground MediaSession service exposing Mystify playback to Android's lock screen,
 * notification shade, HyperOS/MIUI Control Center & Dynamic Island pill, and Bluetooth controls.
 */
public class MediaPlaybackService extends Service {
    private static final String TAG = "Mystify";
    private static final String CHANNEL_ID = "mystify_playback";
    private static final int NOTIFICATION_ID = 1001;

    public static final String ACTION_UPDATE = "com.mystify.app.media.UPDATE";
    public static final String ACTION_CLEAR = "com.mystify.app.media.CLEAR";
    public static final String ACTION_PREV = "com.mystify.app.media.PREV";
    public static final String ACTION_PLAY_PAUSE = "com.mystify.app.media.PLAY_PAUSE";
    public static final String ACTION_NEXT = "com.mystify.app.media.NEXT";
    public static final String ACTION_STOP = "com.mystify.app.media.STOP";

    public static final int CMD_PLAY = 1;
    public static final int CMD_PAUSE = 2;
    public static final int CMD_TOGGLE_PAUSE = 3;
    public static final int CMD_NEXT = 4;
    public static final int CMD_PREVIOUS = 5;
    public static final int CMD_SEEK_TO = 6;
    public static final int CMD_STOP = 7;

    private static native void nativeOnMediaAction(int action, long positionMs);

    private MediaSession session;
    private NotificationManager notifManager;
    private final ExecutorService artExecutor = Executors.newSingleThreadExecutor();

    private String lastTitle = "";
    private String lastArtist = "";
    private String lastAlbum = "";
    private String lastArtUrl = "";
    private long lastDurationMs = 0;
    private long lastPositionMs = 0;
    private boolean lastPlaying = false;
    private boolean lastBuffering = false;
    private boolean hasTrack = false;
    private boolean inForeground = false;

    private String cachedArtUrl = "";
    private Bitmap cachedArt = null;
    private volatile String fetchingArtUrl = "";

    public static void sendUpdate(
            Context ctx,
            String title,
            String artist,
            String album,
            String artUrl,
            long durationMs,
            long positionMs,
            boolean playing,
            boolean buffering,
            boolean hasTrack
    ) {
        try {
            if (!hasTrack) {
                Intent clear = new Intent(ctx, MediaPlaybackService.class);
                clear.setAction(ACTION_CLEAR);
                ctx.stopService(clear);
                return;
            }
            Intent intent = new Intent(ctx, MediaPlaybackService.class);
            intent.setAction(ACTION_UPDATE);
            intent.putExtra("title", title != null ? title : "");
            intent.putExtra("artist", artist != null ? artist : "");
            intent.putExtra("album", album != null ? album : "");
            intent.putExtra("artUrl", artUrl != null ? artUrl : "");
            intent.putExtra("durationMs", durationMs);
            intent.putExtra("positionMs", positionMs);
            intent.putExtra("playing", playing);
            intent.putExtra("buffering", buffering);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && playing) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to update MediaPlaybackService", e);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        notifManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        ensureChannel();

        session = new MediaSession(this, "Mystify");
        session.setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                        | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
        );
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                dispatch(CMD_PLAY, 0);
            }

            @Override
            public void onPause() {
                dispatch(CMD_PAUSE, 0);
            }

            @Override
            public void onSkipToNext() {
                dispatch(CMD_NEXT, 0);
            }

            @Override
            public void onSkipToPrevious() {
                dispatch(CMD_PREVIOUS, 0);
            }

            @Override
            public void onSeekTo(long pos) {
                dispatch(CMD_SEEK_TO, Math.max(0L, pos));
            }

            @Override
            public void onStop() {
                dispatch(CMD_STOP, 0);
            }
        });
        session.setActive(true);
    }

    private void dispatch(int cmd, long posMs) {
        try {
            nativeOnMediaAction(cmd, posMs);
        } catch (UnsatisfiedLinkError e) {
            Log.w(TAG, "nativeOnMediaAction unavailable", e);
        }
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && notifManager != null) {
            NotificationChannel existing = notifManager.getNotificationChannel(CHANNEL_ID);
            if (existing == null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID,
                        "Playback",
                        NotificationManager.IMPORTANCE_LOW
                );
                ch.setDescription("Media playback controls");
                ch.setShowBadge(false);
                ch.enableLights(false);
                ch.enableVibration(false);
                ch.setSound(null, null);
                notifManager.createNotificationChannel(ch);
            }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || intent.getAction() == null) {
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        switch (action) {
            case ACTION_PREV:
                dispatch(CMD_PREVIOUS, 0);
                break;
            case ACTION_PLAY_PAUSE:
                dispatch(CMD_TOGGLE_PAUSE, 0);
                break;
            case ACTION_NEXT:
                dispatch(CMD_NEXT, 0);
                break;
            case ACTION_STOP:
            case ACTION_CLEAR:
                if (ACTION_STOP.equals(action)) {
                    dispatch(CMD_STOP, 0);
                }
                stopPlaybackForeground(true);
                stopSelf();
                break;
            case ACTION_UPDATE:
                hasTrack = true;
                lastTitle = safe(intent.getStringExtra("title"));
                lastArtist = safe(intent.getStringExtra("artist"));
                lastAlbum = safe(intent.getStringExtra("album"));
                lastArtUrl = safe(intent.getStringExtra("artUrl"));
                lastDurationMs = Math.max(0L, intent.getLongExtra("durationMs", 0L));
                lastPositionMs = Math.max(0L, intent.getLongExtra("positionMs", 0L));
                lastPlaying = intent.getBooleanExtra("playing", false);
                lastBuffering = intent.getBooleanExtra("buffering", false);
                maybeFetchArtwork(lastArtUrl);
                publishState();
                break;
            default:
                break;
        }
        return START_NOT_STICKY;
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }

    private void maybeFetchArtwork(String url) {
        if (url.isEmpty() || !(url.startsWith("https://") || url.startsWith("http://"))) {
            if (!cachedArtUrl.isEmpty()) {
                cachedArtUrl = "";
                cachedArt = null;
            }
            return;
        }
        if (url.equals(cachedArtUrl) || url.equals(fetchingArtUrl)) {
            return;
        }
        fetchingArtUrl = url;
        artExecutor.execute(() -> {
            Bitmap bmp = downloadBitmap(url);
            if (!url.equals(fetchingArtUrl)) {
                return;
            }
            fetchingArtUrl = "";
            if (bmp != null) {
                cachedArtUrl = url;
                cachedArt = bmp;
                if (hasTrack && session != null) {
                    publishState();
                }
            }
        });
    }

    private Bitmap downloadBitmap(String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "Spotify/1.3.14.3042");
            conn.connect();
            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return null;
            }
            try (InputStream is = conn.getInputStream()) {
                Bitmap raw = BitmapFactory.decodeStream(is);
                if (raw == null) {
                    return null;
                }
                int maxDim = 512;
                int w = raw.getWidth();
                int h = raw.getHeight();
                if (w > maxDim || h > maxDim) {
                    float scale = Math.min((float) maxDim / w, (float) maxDim / h);
                    Bitmap scaled = Bitmap.createScaledBitmap(
                            raw,
                            Math.max(1, Math.round(w * scale)),
                            Math.max(1, Math.round(h * scale)),
                            true
                    );
                    if (scaled != raw) {
                        raw.recycle();
                    }
                    return scaled;
                }
                return raw;
            }
        } catch (Exception e) {
            Log.d(TAG, "Artwork fetch failed: " + urlStr);
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private void publishState() {
        if (session == null || notifManager == null || !hasTrack) {
            return;
        }
        MediaMetadata.Builder meta = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, lastTitle)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, lastTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, lastArtist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, lastAlbum)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, lastDurationMs);
        if (cachedArt != null && lastArtUrl.equals(cachedArtUrl) && !cachedArt.isRecycled()) {
            meta.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cachedArt);
            meta.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, cachedArt);
        }
        session.setMetadata(meta.build());

        long actions = PlaybackState.ACTION_PLAY
                | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SEEK_TO
                | PlaybackState.ACTION_STOP;
        int state = lastBuffering
                ? PlaybackState.STATE_BUFFERING
                : (lastPlaying ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED);
        float speed = lastPlaying ? 1.0f : 0.0f;
        PlaybackState ps = new PlaybackState.Builder()
                .setActions(actions)
                .setState(state, lastPositionMs, speed, SystemClock.elapsedRealtime())
                .build();
        session.setPlaybackState(ps);

        Notification notification = buildNotification();
        if (lastPlaying) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    );
                } else {
                    startForeground(NOTIFICATION_ID, notification);
                }
                inForeground = true;
            } catch (Exception e) {
                Log.w(TAG, "startForeground failed; posting notification directly", e);
                notifManager.notify(NOTIFICATION_ID, notification);
            }
        } else {
            if (inForeground) {
                stopPlaybackForeground(false);
            }
            try {
                notifManager.notify(NOTIFICATION_ID, notification);
            } catch (Exception e) {
                Log.w(TAG, "notify failed", e);
            }
        }
    }

    private void stopPlaybackForeground(boolean removeNotification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(removeNotification ? STOP_FOREGROUND_REMOVE : STOP_FOREGROUND_DETACH);
        } else {
            stopForeground(removeNotification);
        }
        inForeground = false;
    }

    private PendingIntent actionIntent(String action, int requestCode) {
        Intent i = new Intent(this, MediaPlaybackService.class);
        i.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getService(this, requestCode, i, flags);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MystifyActivity.class);
        open.setAction(Intent.ACTION_MAIN);
        open.addCategory(Intent.CATEGORY_LAUNCHER);
        open.setFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
        );
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, open, flags);

        Notification.MediaStyle style = new Notification.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        b.setSmallIcon(R.drawable.ic_notif_music)
                .setContentTitle(lastTitle.isEmpty() ? "Mystify" : lastTitle)
                .setContentText(lastArtist)
                .setSubText(lastAlbum.isEmpty() ? null : lastAlbum)
                .setContentIntent(contentIntent)
                .setDeleteIntent(actionIntent(ACTION_STOP, 4))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setOnlyAlertOnce(true)
                .setOngoing(lastPlaying)
                .setStyle(style)
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_media_prev, "Previous", actionIntent(ACTION_PREV, 1)).build())
                .addAction(new Notification.Action.Builder(
                        lastPlaying ? R.drawable.ic_media_pause : R.drawable.ic_media_play,
                        lastPlaying ? "Pause" : "Play",
                        actionIntent(ACTION_PLAY_PAUSE, 2)).build())
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_media_next, "Next", actionIntent(ACTION_NEXT, 3)).build());

        if (cachedArt != null && lastArtUrl.equals(cachedArtUrl) && !cachedArt.isRecycled()) {
            b.setLargeIcon(cachedArt);
        }
        return b.build();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        dispatch(CMD_STOP, 0);
        stopPlaybackForeground(true);
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        artExecutor.shutdownNow();
        if (session != null) {
            session.setActive(false);
            session.release();
            session = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
