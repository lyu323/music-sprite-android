package com.yuanbao.musicsprite

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var onlineButton: Button
    private lateinit var sourceButton: Button
    private lateinit var skinButtons: MutableList<Button>
    private val prefs by lazy { getSharedPreferences("sprite", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    // ---------- UI ----------
    private fun buildUi(): android.view.View {
        val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(28))
            setBackgroundColor(Color.parseColor("#F4F7FF"))
        }

        root.addView(TextView(this).apply {
            text = "♪ 桌面音乐精灵"
            textSize = 26f
            setTextColor(Color.parseColor("#1F2A44"))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "立绘桌宠 · 换装 · 真实播放器歌词 · 粒子特效"
            textSize = 13f
            setTextColor(Color.parseColor("#68748F"))
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.topMargin = dp(4); lp.bottomMargin = dp(18)
            layoutParams = lp
        })

        status = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#3B4A6B"))
            setLineSpacing(dp(4).toFloat(), 1f)
            val gd = GradientDrawable().apply {
                setColor(Color.WHITE); cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#E1E8FA"))
            }
            background = gd
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        root.addView(status, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(18) })

        root.addView(makeButton("① 授予悬浮窗权限", "#5B7CFA") { openOverlaySettings() })
        root.addView(makeButton("② 授予通知使用权（读正在播放）", "#5B7CFA") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        root.addView(makeButton("③ 授予通知权限（Android 13+）", "#5B7CFA") {
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2001)
            } else toast("当前系统无需此项")
        })

        toggle = makeButton("启动精灵", "#FF7AA2") { toggleSprite() }
        root.addView(toggle, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        root.addView(TextView(this).apply {
            text = "在线歌词（按歌名自动拉 LRC）"
            textSize = 14f
            setTextColor(Color.parseColor("#1F2A44"))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12); bottomMargin = dp(8) })

        onlineButton = makeButton("在线歌词：开", "#37B98B") { toggleOnline() }
        root.addView(onlineButton)
        sourceButton = makeButton("优先源：LRCLIB", "#6C7BD1") { toggleSource() }
        root.addView(sourceButton)
        root.addView(makeButton("清除在线歌词缓存", "#8C9BB8") {
            val n = OnlineLyrics.clearCache(this)
            if (SpriteService.isRunning) {
                startService(Intent(this@MainActivity, SpriteService::class.java)
                    .setAction(SpriteService.ACTION_LYRICS_REFRESH))
            }
            toast("已清除 $n 份缓存，正在重新拉取")
            refresh()
        })

        root.addView(TextView(this).apply {
            text = "换装（也可双击桌宠切换）"
            textSize = 14f
            setTextColor(Color.parseColor("#1F2A44"))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20); bottomMargin = dp(8) })

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        skinButtons = mutableListOf()
        SkinManager.SKINS.forEachIndexed { i, s ->
            val b = makeButton(s.name, "#8C9BB8") { chooseSkin(i) }
            row.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginEnd = if (i < SkinManager.SKINS.lastIndex) dp(8) else 0
            })
            skinButtons.add(b)
        }
        root.addView(row, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(this).apply {
            text = "歌词优先级：本地 LRC > 在线缓存 > 双源在线拉取 > 显示歌名\n" +
                    "双源：LRCLIB（国际曲） + 网易云公开接口（中文曲），\n" +
                    "首选失败自动切另一源，命中后写入缓存。\n\n" +
                    "手动放置目录\n${LrcParser.lrcDirectory(this@MainActivity)}\n" +
                    "在线缓存目录\n${OnlineLyrics.cachePath(this@MainActivity)}\n\n" +
                    "支持 [mm:ss.xx] 标准 LRC、多时间标签与 [offset:]；\n" +
                    "两源都只接受带时间轴的逐句歌词，纯文本不会假装同步。\n" +
                    "开启在线后，歌名与歌手会发送给 lrclib.net 与 music.163.com\n" +
                    "用于检索；关闭开关即完全离线，只读本机文件。\n" +
                    "网易云接口为非公开接口，可能随对方调整而失效，\n" +
                    "届时会自动回落到 LRCLIB 或本地 LRC。\n\n" +
                    "提示：部分国产 ROM 还需在「电池优化 / 自启动」里放行本应用，\n" +
                    "否则锁屏后悬浮窗可能被系统回收。"
            textSize = 12f
            setTextColor(Color.parseColor("#68748F"))
            setLineSpacing(dp(3).toFloat(), 1f)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })

        return ScrollView(this).apply { addView(root) }
    }

    private fun makeButton(label: String, color: String, onClick: () -> Unit): Button {
        val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }
        return Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(color))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            gravity = Gravity.CENTER
            setOnClickListener { onClick() }
        }.also {
            it.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        }
    }

    // ---------- 逻辑 ----------
    private fun refresh() {
        val overlay = overlayGranted()
        val listener = listenerGranted()
        val notif = notifGranted()
        status.text = buildString {
            append("权限状态\n")
            append(if (overlay) "✓" else "✗").append(" 悬浮窗（显示在其他应用上层）\n")
            append(if (listener) "✓" else "✗").append(" 通知使用权（读取播放器歌名/进度）\n")
            append(if (notif) "✓" else "✗").append(" 通知权限（常驻服务通知）\n")
            append(if (OnlineLyrics.isEnabled(this@MainActivity)) "✓" else "✗")
                .append(" 在线双源歌词 · 缓存 ").append(OnlineLyrics.cacheCount(this@MainActivity))
                .append(" 首\n")
            append("  优先 ").append(OnlineLyrics.preferredName(this@MainActivity))
                .append(" · 失败自动切另一源\n")
            append(if (SpriteService.isRunning) "● 精灵运行中" else "○ 精灵未启动")
        }
        toggle.text = if (SpriteService.isRunning) "关闭精灵" else "启动精灵"
        val on = OnlineLyrics.isEnabled(this)
        onlineButton.text = if (on) "在线歌词：开（点此关闭）" else "在线歌词：关（点此开启）"
        (onlineButton.background as? GradientDrawable)?.setColor(
            Color.parseColor(if (on) "#37B98B" else "#8C9BB8")
        )
        val netease = OnlineLyrics.preferred(this) == OnlineLyrics.SRC_NETEASE
        sourceButton.text = if (netease) "优先源：网易云（点此切换）" else "优先源：LRCLIB（点此切换）"
        (sourceButton.background as? GradientDrawable)?.setColor(
            Color.parseColor(if (netease) "#E46A6A" else "#6C7BD1")
        )
        val selected = prefs.getInt(SkinManager.PREF_SKIN, 0)
        skinButtons.forEachIndexed { i, b ->
            val color = if (i == selected) SkinManager.SKINS[i].accent else Color.parseColor("#8C9BB8")
            (b.background as? GradientDrawable)?.setColor(color)
        }
    }

    private fun chooseSkin(i: Int) {
        prefs.edit().putInt(SkinManager.PREF_SKIN, i).apply()
        if (SpriteService.isRunning) {
            startService(Intent(this, SpriteService::class.java)
                .setAction(SpriteService.ACTION_SKIN)
                .putExtra(SpriteService.EXTRA_SKIN, i))
        }
        toast("已换装：${SkinManager.SKINS[i].name}")
        refresh()
    }

    private fun toggleOnline() {
        val on = !OnlineLyrics.isEnabled(this)
        OnlineLyrics.setEnabled(this, on)
        if (SpriteService.isRunning) {
            startService(Intent(this, SpriteService::class.java)
                .setAction(SpriteService.ACTION_LYRICS_REFRESH))
        }
        toast(if (on) "已开启在线歌词（LRCLIB），切歌后自动拉取" else "已关闭在线歌词，完全离线")
        refresh()
    }

    private fun toggleSource() {
        val next = if (OnlineLyrics.preferred(this) == OnlineLyrics.SRC_LRCLIB)
            OnlineLyrics.SRC_NETEASE else OnlineLyrics.SRC_LRCLIB
        OnlineLyrics.setPreferred(this, next)
        if (SpriteService.isRunning) {
            startService(Intent(this, SpriteService::class.java)
                .setAction(SpriteService.ACTION_LYRICS_REFRESH))
        }
        toast("已切换为 ${OnlineLyrics.preferredName(this)}，另一源自动兜底")
        refresh()
    }

    private fun toggleSprite() {
        if (SpriteService.isRunning) {
            stopService(Intent(this, SpriteService::class.java))
            toast("精灵已休息")
        } else {
            if (!overlayGranted()) {
                toast("请先授予悬浮窗权限")
                openOverlaySettings()
                return
            }
            if (!notifGranted() && Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2001)
            }
            val i = Intent(this, SpriteService::class.java)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            toast("精灵启动啦 · 双击换装 / 拖动移位")
        }
        handlerDelayedRefresh()
    }

    private fun handlerDelayedRefresh() {
        toggle.postDelayed({ refresh() }, 400)
    }

    private fun openOverlaySettings() {
        if (Build.VERSION.SDK_INT >= 23) {
            val i = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(i)
        } else toast("当前系统无需单独授权")
    }

    private fun overlayGranted(): Boolean =
        Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)

    private fun listenerGranted(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return !flat.isNullOrEmpty() && flat.contains(packageName)
    }

    private fun notifGranted(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
