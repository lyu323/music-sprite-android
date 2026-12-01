@echo off
setlocal
set APP_HOME=%~dp0
set JAR=%APP_HOME%gradle\wrapper\gradle-wrapper.jar

if not exist "%JAR%" (
    echo == 首次运行：缺少 gradle-wrapper.jar ==
    where gradle >nul 2>nul
    if errorlevel 1 (
        echo 未找到 Gradle。请安装 Gradle 8.7 + JDK 17，或用 Android Studio 打开本工程。
        exit /b 1
    )
    pushd "%APP_HOME%"
    gradle wrapper --gradle-version 8.7 --distribution-type bin
    popd
)

java -classpath "%JAR%" org.gradle.wrapper.GradleWrapperMain %*
