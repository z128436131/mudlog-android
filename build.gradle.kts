// 根构建脚本：只声明插件版本，不在此应用（版本按 SPEC 锁定，勿改）
plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
    id("org.jetbrains.kotlin.kapt") version "1.9.24" apply false
}