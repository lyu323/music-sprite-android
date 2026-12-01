# 音乐精灵 · 单一工程（Android 主产物 + 桌面原型）

**一个仓库，四块功能全齐**：立绘桌宠（PNG 序列帧 + 换装）、真实播放器歌词同步、**在线歌词自动拉取**、粒子特效。主交付物是 Android APK；PC 版原型收在 `desktop-legacy/`，同仓库保留但不参与打包。

---

## ✅ APK 已经编译好了（真包）

**仓库**：https://github.com/lyu323/music-sprite-android

| 入口 | 链接 |
|---|---|
| Release 页面（推荐） | https://github.com/lyu323/music-sprite-android/releases/latest |
| Release 直链 | https://github.com/lyu323/music-sprite-android/releases/download/v1.0.5/default.apk |
| 仓库内 APK 直链（ASCII 名） | https://raw.githubusercontent.com/lyu323/music-sprite-android/main/dist/MusicSprite.apk |
| 仓库内 APK（中文名，文件页） | https://github.com/lyu323/music-sprite-android/blob/main/dist/音乐精灵.apk |

`dist/` 里的 APK 由 GitHub Actions 用 JDK 17 + Android SDK 34 + Gradle 8.7 编译产出，debug 签名，1.9 MB，已校验含 `classes.dex`、`AndroidManifest.xml` 与 42 张立绘序列帧。传到 Android 手机直接安装即可。

每次 push 或手动 `Run workflow` 都会重新编译、更新 `dist/` 并发布新 Release。构建日志：https://github.com/lyu323/music-sprite-android/actions

> Release 附件的中文名会被 GitHub 归一成 `default.apk`，这是平台行为，不影响安装；仓库 `dist/` 里保留了中文名副本。

---

## 四块功能怎么落地的

| 需求 | 实现 |
|---|---|
| 立绘桌宠 + 换装 | `SpriteView` 状态机播放 `assets/skins/skinN/*.png`；3 套皮肤 × 14 帧，双击桌宠或设置页切换 |
| 真实播放器歌词 | `MediaListenerService`（通知使用权）→ `MediaSessionManager` 读活动媒体会话的歌名/歌手/时长/实时进度 |
| **双源在线歌词** | `OnlineLyrics` 接 LRCLIB（国际曲）+ 网易云公开接口（中文曲），首选失败自动切另一源，按歌名拉带时间轴的 LRC，自动缓存、可一键关闭 |
| 粒子特效 | `ParticleSystem`：音符 / 四角星 / 光点 + 拖尾 + 重力，纯 Canvas，切歌、换句、换装、节拍时爆发 |

**为什么不是 Electron**：手机没有 PC 那套「无边框置顶透明窗口」体系，Electron 也无法在 Android 上创建系统级悬浮窗。改用原生 `TYPE_APPLICATION_OVERLAY` + 前台服务承载桌宠，粒子用 Canvas 直接画——包体小、帧率稳、能常驻桌面，视觉对应 Electron 版且更省电。

## 一、构建出 APK（四选一）

环境：**Android Studio Hedgehog+ / JDK 17 / Android SDK 34 / Gradle 8.7**，只有两个 Gradle 插件，`app/build.gradle` 里 **零第三方依赖**（在线歌词用系统 `HttpURLConnection` + `org.json`）。

**方式 A · Android Studio**
`File → Open` 选中本目录 → Gradle Sync → `Build → Build APK(s)` → `app/build/outputs/apk/debug/app-debug.apk`。
若提示缺少 `gradle-wrapper.jar`（仓库不携带二进制），先执行方式 C 的第一行生成，或让 Studio 自动修复。

**方式 B · 一条命令**
```bash
export ANDROID_HOME=/你的/Android/Sdk
bash 一键构建.sh
```
自动补 Wrapper、写 `local.properties`，产出根目录 `音乐精灵.apk`。

**方式 C · 本机 Gradle**
```bash
gradle wrapper --gradle-version 8.7 --distribution-type bin
./gradlew assembleDebug
```

**方式 D · 云端出包（零本机环境，推荐）**
内置 `.github/workflows/build-apk.yml`：push 到 GitHub 自动编译，或 Actions 页点 `Run workflow`；完成后下载 Artifact `音乐精灵-apk`。工作流用 `gradle/actions/setup-gradle@v3` 生成 wrapper，不依赖任何外部二进制下载。

安装：`adb install 音乐精灵.apk`，或把文件传到手机点安装。

## 二、首次使用：4 步授权

1. **悬浮窗权限** → 系统设置打开「显示在其他应用上层」
2. **通知使用权** → 找到「音乐精灵」允许（读取第三方播放器媒体会话的唯一合法入口）
3. **通知权限**（Android 13+）→ 允许，用于常驻前台服务通知
4. **启动精灵** → 桌宠出现在桌面

再打开任意播放器（网易云 / QQ 音乐 / Spotify / YouTube Music / 本地播放器等）放首歌，气泡自动跟歌词走。

> 部分国产 ROM 还需在「自启动 / 电池优化」里放行，否则锁屏后悬浮窗可能被回收。

## 三、双源在线歌词

设置页有**总开关**（默认开）和**优先源切换**（默认 LRCLIB 优先）。切歌时：

```
手动放置的本地 LRC  >  本机在线缓存  >  首选源  >  备用源  >  显示歌名兜底
```

| 源 | 端点 | 适合 |
|---|---|---|
| LRCLIB | `lrclib.net/api/get` → `api/search` | 国际曲、标准 `syncedLyrics` |
| 网易云 | `music.163.com/api/search/get` → `api/song/lyric` | 中文曲、国内直连快 |

- 首选失败**自动切另一源**；两源都只接受带 `[mm:ss.xx]` 时间轴的词，纯文本不假装逐句同步
- 命中后写入私有缓存，同一首歌离线也能逐句显示；设置页可一键清缓存
- 8 秒超时、单线程池、同曲请求去重、失败后本首不再重试；回调回主线程，切歌丢弃过期结果
- 关闭总开关即**完全离线**，只读本机 LRC，不发任何网络请求
- 隐私：开启后歌名与歌手会发送给 `lrclib.net` 与 `music.163.com`，设置页有明文提示

> 两个都是第三方服务：LRCLIB 由社区维护，网易云为非公开接口，均可能变动或受限。任一失效都会自动回落，中文冷门曲也可手动放本地 LRC。

## 四、手动放 LRC

目录（设置页会显示实际路径）：

```
/storage/emulated/0/Android/data/com.yuanbao.musicsprite/files/lrc/歌名.lrc
```

支持 `[mm:ss.xx]`、一行多标签、乱序自动排序、`[offset:±毫秒]`；文件名候选 `歌名.lrc` / `歌手 - 歌名.lrc` / `歌名 - 歌手.lrc` / `lyrics.lrc`。

找不到任何歌词时只显示「♪ 歌名」＋来源提示，**不会套假词**。`assets/lrc/demo.lrc` 是原创示例，仅作格式参考，不再自动套到真实歌曲上。

## 五、换成自己的立绘

覆盖同名文件即可，不用改代码：

```
app/src/main/assets/skins/skin{0,1,2}/
├── idle_0..3.png   呼吸
├── blink_0..1.png  眨眼
├── sing_0..3.png   张嘴唱歌
└── happy_0..3.png  开心跳跃
```

透明底 PNG，建议 256×320，角色居中。改帧数 → `SkinManager.FRAMES`；加第 4 套 → `SKINS` 加一项并建 `skin3/`。重新生成自带立绘：`python tools/gen_assets.py`。

## 六、交互

| 操作 | 效果 |
|---|---|
| 拖动 | 移动桌宠（带边界限制） |
| 单击 | 开心动作 + 粒子爆发 |
| 双击 | 切换下一套换装 |
| 通知栏「关闭精灵」 | 停止悬浮窗与前台服务 |

## 七、已知限制（重要）

1. **粒子/律动不是真实频谱**：Android 不向第三方开放「别的应用正在播放的 PCM」，`Visualizer` 只能抓自己进程的音频会话。视觉律动由播放状态 + 实时进度 + 歌词行切换 + 节拍脉冲驱动；要真 FFT 需自带播放器或系统级权限。
2. **播放器差异**：各家 `MediaSession` 元数据完整度不同，少数不给时长/进度；已做通知文案降级。完全不发布媒体会话的播放器只能显示歌名。
3. **在线歌词依赖第三方服务**：LRCLIB 与网易云接口均可能不可达 / 未收录 / 变动，双源互为兜底，都不阻塞桌宠。
4. **系统限制**：Android 10+ 限制后台启动 Activity、12+ 限制后台启动前台服务、15+ 要求 `SYSTEM_ALERT_WINDOW` 且已有可见叠加窗口才能启动某些前台服务。本工程用「用户主动点启动」＋ `specialUse` 前台服务类型规避；上架商店时该类型需填用途说明，自用/内测不受影响。
5. **常驻通知不可划掉**：前台服务的系统要求，保证桌宠不被杀。
6. **歌词版权**：请使用你有使用权的 LRC，示例词为原创。

## 八、目录结构

```
MusicSpriteAndroid/                 ← 仓库根 = Gradle 工程根（可直接 push）
├── app/src/main/
│   ├── AndroidManifest.xml          # 悬浮窗 / 前台服务 / 通知监听 / INTERNET
│   ├── java/com/yuanbao/musicsprite/
│   │   ├── MainActivity.kt          # 权限引导 + 换装 + 在线歌词开关/清缓存
│   │   ├── SpriteService.kt         # 前台服务 + WindowManager 悬浮窗
│   │   ├── SpriteView.kt            # 序列帧 / 状态机 / 歌词气泡 / 拖拽
│   │   ├── MediaListenerService.kt  # 真实播放器媒体会话 + 实时进度
│   │   ├── OnlineLyrics.kt          # ★ LRCLIB + 网易云双源 + 缓存 + 去重
│   │   ├── LrcParser.kt             # LRC 解析 / 本地 / 缓存读写
│   │   ├── SkinManager.kt           # 换装与 PNG 帧缓存
│   │   ├── ParticleSystem.kt        # Canvas 粒子引擎
│   │   └── NowPlayingBus.kt         # 进程内状态总线
│   ├── assets/skins/skin{0,1,2}/    # 42 张立绘序列帧
│   ├── assets/lrc/demo.lrc
│   └── res/                         # 主题 / 图标 / 通知小图标
├── dist/                            # ★ 已编译好的真 APK（Actions 自动更新）
│   ├── 音乐精灵.apk
│   └── MusicSprite.apk
├── desktop-legacy/                  # PC 版 PyQt5 原型（同仓库，不参与 APK）
│   └── 桌面音乐精灵.py
├── tools/gen_assets.py              # 重新生成立绘素材
├── tools/gen_preview.py             # 重新生成预览图与通知图标
├── .github/workflows/build-apk.yml  # ★ 云端自动产出真 APK
├── gradlew / gradlew.bat / gradle/wrapper/
├── 一键构建.sh
├── 怎么拿到APK.txt
├── 手机版效果预览.png
└── 三套换装.png
```
