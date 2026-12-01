package com.yuanbao.musicsprite

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Icon
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast

/** 前台服务持有 TYPE_APPLICATION_OVERLAY 悬浮窗，保证桌宠常驻 */
class SpriteService : Service(), SpriteView.Callback {

    companion object {
        const val CHANNEL_ID = "sprite_foreground"
        const val ACTION_CLOSE = "com.yuanbao.musicsprite.CLOSE"
        const val ACTION_SKIN = "com.yuanbao.musicsprite.SKIN"
        const val ACTION_LYRICS_REFRESH = "com.yuanbao.musicsprite.LYRICS_REFRESH"
        const val EXTRA_SKIN = "skin_id"
        private const val NOTIF_ID = 1001

        @Volatile
        var isRunning = false
            private set
    }

    private lateinit var wm: WindowManager
    private var sprite: SpriteView? = null
    private var lp: WindowManager.LayoutParams? = null
    private val busListener: NowPlayingListener = { np -> sprite?.onNowPlaying(np) }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIF_ID, buildNotification())

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先授予「悬浮窗」权限", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }

        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val v = SpriteView(this).also { it.callback = this }
        sprite = v

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 220
            title = "MusicSprite"
        }
        lp = params

        runCatching { wm.addView(v, params) }
            .onFailure {
                Toast.makeText(this, "悬浮窗添加失败：${it.message}", Toast.LENGTH_LONG).show()
                stopSelf()
                return
            }

        NowPlayingBus.register(busListener)
        v.onNowPlaying(NowPlayingBus.current)
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CLOSE -> { stopSelf(); return START_NOT_STICKY }
            ACTION_SKIN -> sprite?.setSkin(intent.getIntExtra(EXTRA_SKIN, 0))
            ACTION_LYRICS_REFRESH -> sprite?.refreshLyrics()
        }
        return START_STICKY
    }

    // ---------- SpriteView.Callback ----------
    override fun moveBy(dx: Float, dy: Float) {
        val p = lp ?: return
        val v = sprite ?: return
        val maxX = resources.displayMetrics.widthPixels - v.width / 3
        val maxY = resources.displayMetrics.heightPixels - v.height / 3
        p.x = (p.x + dx.toInt()).coerceIn(-v.width / 3, maxX)
        p.y = (p.y + dy.toInt()).coerceIn(-v.height / 3, maxY)
        runCatching { wm.updateViewLayout(v, p) }
    }

    override fun onDoubleTap() {
        sprite?.nextSkin()
    }

    // ---------- 通知 ----------
    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = getString(R.string.channel_desc) }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val close = PendingIntent.getService(
            this, 1, Intent(this, SpriteService::class.java).setAction(ACTION_CLOSE),
            PendingIntent.FLAG_IMMUTABLE
        )
        val icon = Icon.createWithResource(this, R.drawable.ic_stat)
        val action = Notification.Action.Builder(icon, getString(R.string.notif_action_close), close).build()

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(open)
            .addAction(action)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    override fun onDestroy() {
        isRunning = false
        NowPlayingBus.unregister(busListener)
        sprite?.let { v -> runCatching { wm.removeViewImmediate(v) } }
        sprite = null
        lp = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
