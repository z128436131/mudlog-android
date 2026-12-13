@echo off
REM ---------------------------------------------------------------------------
REM MudLog 命令行入口（文本壳）
REM 本工程未附带 gradle-wrapper.jar，缺少该 jar 时会给出明确提示而不是抛出
REM 一堆 Java 异常。请先按提示生成 wrapper。
REM ---------------------------------------------------------------------------

setlocal
set DIRNAME=%~dp0

if not exist "%DIRNAME%gradle\wrapper\gradle-wrapper.jar" (
    echo [MudLog] 缺少 gradle\wrapper\gradle-wrapper.jar
    echo.
    echo 解决办法（任选其一）：
    echo   1^) 用 Android Studio 打开本目录并等待 Gradle Sync，它会自动生成；
    echo   2^) 已安装 Gradle 8.x 时，在本目录执行： gradle wrapper --gradle-version 8.7
    echo.
    exit /b 1
)

if defined JAVA_HOME (
    set JAVA_EXE=%JAVA_HOME%\bin\java.exe
) else (
    set JAVA_EXE=java
)

"%JAVA_EXE%" -Xmx64m -Dfile.encoding=UTF-8 ^
    -classpath "%DIRNAME%gradle\wrapper\gradle-wrapper.jar" ^
    org.gradle.wrapper.GradleWrapperMain %*

endlocal
