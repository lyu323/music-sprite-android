#!/usr/bin/env bash
# 一键产出可直接安装的 debug APK
set -euo pipefail
cd "$(dirname "$0")"

echo "== 0. 环境检查 =="
command -v java >/dev/null || { echo "缺少 JDK 17"; exit 1; }
java -version 2>&1 | head -1

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -n "$SDK" ]; then
    printf 'sdk.dir=%s\n' "$SDK" > local.properties
    echo "Android SDK: $SDK"
else
    echo "未设置 ANDROID_HOME：将依赖 Android Studio 默认 SDK 路径或 local.properties"
fi

if [ ! -f gradle/wrapper/gradle-wrapper.jar ]; then
    echo "== 1. 生成 Gradle Wrapper =="
    if command -v gradle >/dev/null 2>&1; then
        gradle wrapper --gradle-version 8.7 --distribution-type bin
    else
        echo "需要本机 Gradle 8.7（或直接用 Android Studio 打开工程点 Build APK）"
        exit 1
    fi
fi

echo "== 2. 编译 =="
chmod +x gradlew
./gradlew assembleDebug --no-daemon --stacktrace

APK="app/build/outputs/apk/debug/app-debug.apk"
if [ ! -f "$APK" ]; then echo "构建未产出 APK，请看上方报错"; exit 1; fi
cp "$APK" "音乐精灵.apk"
echo ""
echo "✅ 完成：$(pwd)/音乐精灵.apk"
echo "   传到手机安装即可（debug 签名，可直接 adb install）。"
