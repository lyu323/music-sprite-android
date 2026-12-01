package com.yuanbao.musicsprite

import android.os.Handler
import android.os.Looper

/** 从真实播放器媒体会话读到的「正在播放」快照 */
data class NowPlaying(
    val title: String = "",
    val artist: String = "",
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val isPlaying: Boolean = false,
    val sourcePackage: String = ""
)

typealias NowPlayingListener = (NowPlaying) -> Unit

/** 极轻量的进程内状态总线：媒体监听服务 -> 悬浮窗 View */
object NowPlayingBus {
    @Volatile
    var current: NowPlaying = NowPlaying()
        private set

    private val listeners = ArrayList<NowPlayingListener>()
    private val main = Handler(Looper.getMainLooper())

    fun update(n: NowPlaying) {
        current = n
        main.post {
            listeners.toList().forEach { runCatching { it(n) } }
        }
    }

    fun register(l: NowPlayingListener) {
        main.post { if (!listeners.contains(l)) listeners.add(l) }
    }

    fun unregister(l: NowPlayingListener) {
        main.post { listeners.remove(l) }
    }
}
