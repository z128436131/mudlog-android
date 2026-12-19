package com.mudlog

import android.content.Context
import androidx.room.Room
import com.mudlog.data.db.AppDatabase
import com.mudlog.data.io.PrintHelper
import com.mudlog.data.backup.BackupManager
import com.mudlog.data.repo.FieldConfigRepository
import com.mudlog.data.repo.RecordRepository

/**
 * 手动依赖注入容器（不引入 Hilt）。
 * 在 Application.onCreate 中创建一次，全局复用。
 */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val db: AppDatabase = Room.databaseBuilder(
        appContext,
        AppDatabase::class.java,
        "mudlog.db"
    ).build()

    val recordRepo: RecordRepository = RecordRepository(db.recordDao())

    val fieldRepo: FieldConfigRepository = FieldConfigRepository(appContext)

    val printHelper: PrintHelper = PrintHelper(appContext)

    val backupManager: BackupManager = BackupManager(appContext, recordRepo, fieldRepo)
}