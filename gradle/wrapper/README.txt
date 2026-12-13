MudLog —— Gradle Wrapper 说明
================================

本工程**没有附带**二进制文件 gradle-wrapper.jar（无法在纯文本环境生成）。

两种使用方式：

1) Android Studio（推荐）
   直接用 Android Studio 打开工程根目录 MudLog/，等待 Gradle Sync。
   Android Studio 会按照 gradle-wrapper.properties 里的 Gradle 8.7 自动下载
   Gradle 发行包与依赖，并自动补生成 gradle-wrapper.jar 与 gradlew / gradlew.bat。

2) 命令行（本机已装 Gradle 8.x）
   在工程根目录执行：
       gradle wrapper --gradle-version 8.7
   之后即可使用 gradlew.bat assembleDebug 等命令。

注意：
- 首次同步需要联网（下载 Gradle 8.7、AGP 8.5.2、Compose 等依赖）。
- 若 Android Studio 提示 "Could not install Gradle distribution"，请检查网络或
  在 Settings -> Build Tools -> Gradle 中改用本机已安装的 Gradle 8.7。
