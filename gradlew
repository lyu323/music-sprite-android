#!/usr/bin/env bash
set -e

APP_HOME="$(cd "$(dirname "$0")" && pwd)"
JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"

if [ ! -f "$JAR" ]; then
    echo "== 首次运行：缺少 gradle-wrapper.jar，尝试生成本地 wrapper =="
    if command -v gradle >/dev/null 2>&1; then
        (cd "$APP_HOME" && gradle wrapper --gradle-version 8.7 --distribution-type bin)
    else
        echo "未找到本机 Gradle。"
        echo "请安装 Gradle 8.7 + JDK 17，或直接用 Android Studio 打开本工程（会自动生成 wrapper）。"
        exit 1
    fi
fi

exec java -classpath "$JAR" org.gradle.wrapper.GradleWrapperMain "$@"
