package com.mudlog

import android.app.Application

/** 应用入口：创建手动 DI 容器 */
class MudLogApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        container = AppContainer(this)
    }
}