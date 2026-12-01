package com.yuanbao.musicsprite

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * 通过「通知使用权」拿到系统所有活动 MediaSession，
 * 从而读取网易云 / QQ 音乐 / Spotify / YouTube Music 等真实播放器
 * 的歌名、歌手、时长与实时进度，交给 LRC 同步。
 */
class MediaListenerService : NotificationListenerService() {

    companion object {
        private const val TAG = "MediaListener"
        private const val TICK_MS = 250L
    }

    private lateinit var msm: MediaSessionManager
    private val handler = Handler(Looper.getMainLooper())
    private val attached = HashMap<MediaController, MediaController.Callback>()
    private var publishedTitle = ""

    private val ticker = object : Runnable {
        override fun run() {
            publish()
            handler.postDelayed(this, TICK_MS)
        }
    }

    private val sessionsChanged =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            attach(controllers ?: emptyList())
            publish()
        }

    override fun onCreate() {
        super.onCreate()
        msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val cn = ComponentName(this, MediaListenerService::class.java)
        try {
            msm.addOnActiveSessionsChangedListener(sessionsChanged, cn)
            attach(msm.getActiveSessions(cn))
        } catch (e: SecurityException) {
            Log.w(TAG, "尚未授予通知使用权：${e.message}")
        }
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        publish()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        handler.removeCallbacks(ticker)
        detachAll()
        runCatching { msm.removeOnActiveSessionsChangedListener(sessionsChanged) }
        NowPlayingBus.update(NowPlaying())
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        // 降级兼容：少数播放器只发通知、不发布 MediaSession
        if (sbn == null || NowPlayingBus.current.title.isNotBlank()) return
        val extras = sbn.notification?.extras ?: return
        if (extras.getString(Notification.EXTRA_TEMPLATE) == null &&
            !extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return
        val title = (extras.getCharSequence(Notification.EXTRA_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty()
        if (title.isBlank() || title == publishedTitle) return
        publishedTitle = title
        NowPlayingBus.update(
            NowPlaying(
                title = title,
                artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
                isPlaying = true,
                sourcePackage = sbn.packageName ?: ""
            )
        )
    }

    // ---------- MediaSession ----------
    private fun attach(controllers: List<MediaController>) {
        detachAll()
        for (c in controllers) {
            val cb = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
                override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
                override fun onSessionDestroyed() {
                    runCatching { refresh() }
                }
            }
            runCatching {
                c.registerCallback(cb)
                attached[c] = cb
            }
        }
    }

    private fun detachAll() {
        for ((c, cb) in attached) runCatching { c.unregisterCallback(cb) }
        attached.clear()
    }

    private fun refresh() {
        val cn = ComponentName(this, MediaListenerService::class.java)
        runCatching { attach(msm.getActiveSessions(cn)); publish() }
    }

    private fun pick(): MediaController? {
        if (attached.isEmpty()) return null
        var best: MediaController? = null
        for (c in attached.keys) {
            val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
            if (playing) return c
            if (c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) != null) best = c
        }
        return best ?: attached.keys.firstOrNull()
    }

    private fun publish() {
        val c = pick()
        if (c == null) {
            if (NowPlayingBus.current.title.isNotEmpty()) NowPlayingBus.update(NowPlaying())
            return
        }
        val md = c.metadata
        val st = c.playbackState
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val artist = (md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM)).orEmpty()
        val duration = runCatching { md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L }
            .getOrDefault(0L)
        val playing = st?.state == PlaybackState.STATE_PLAYING

        var pos = st?.position ?: 0L
        if (playing && st != null) {
            val delta = SystemClock.elapsedRealtime() - st.lastPositionUpdateTime
            pos += (delta * st.playbackSpeed).toLong()
        }
        if (duration > 0) pos = pos.coerceIn(0L, duration)

        NowPlayingBus.update(
            NowPlaying(
                title = title,
                artist = artist,
                durationMs = duration,
                positionMs = pos.coerceAtLeast(0L),
                isPlaying = playing,
                sourcePackage = runCatching { c.packageName }.getOrDefault("")
            )
        )
    }
}
