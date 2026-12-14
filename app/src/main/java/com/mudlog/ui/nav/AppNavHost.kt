package com.mudlog.ui.nav

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mudlog.AppContainer
import com.mudlog.ui.detail.DetailScreen
import com.mudlog.ui.edit.EditScreen
import com.mudlog.ui.list.ListScreen
import com.mudlog.ui.printer.PrinterScreen
import com.mudlog.ui.settings.SettingsScreen

/** 路由常量与构造方法 */
object Routes {
    const val LIST = "list"
    const val SETTINGS = "settings"

    const val ARG_RECORD_ID = "recordId"

    /** 编辑页：recordId 为可选查询参数，-1 表示新增 */
    const val EDIT = "edit?recordId={recordId}"

    /** 详情页 */
    const val DETAIL = "detail/{recordId}"

    /** 蓝牙小票打印页：recordId = -1 表示打印全部 */
    const val PRINTER = "printer?recordId={recordId}"

    fun edit(recordId: Long = -1L): String = "edit?recordId=$recordId"

    fun detail(recordId: Long): String = "detail/$recordId"

    fun printer(recordId: Long = -1L): String = "printer?recordId=$recordId"
}

/** 应用导航图 */
@Composable
fun AppNavHost(container: AppContainer) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Routes.LIST
    ) {
        composable(Routes.LIST) {
            ListScreen(
                container = container,
                onOpenDetail = { id -> navController.navigate(Routes.detail(id)) },
                onAdd = { navController.navigate(Routes.edit(-1L)) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenPrinter = { navController.navigate(Routes.printer(-1L)) }
            )
        }

        composable(
            route = Routes.EDIT,
            arguments = listOf(
                navArgument(Routes.ARG_RECORD_ID) {
                    type = NavType.LongType
                    defaultValue = -1L
                }
            )
        ) { entry ->
            val recordId = entry.arguments?.getLong(Routes.ARG_RECORD_ID) ?: -1L
            EditScreen(
                container = container,
                recordId = recordId,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Routes.DETAIL,
            arguments = listOf(
                navArgument(Routes.ARG_RECORD_ID) {
                    type = NavType.LongType
                }
            )
        ) { entry ->
            val recordId = entry.arguments?.getLong(Routes.ARG_RECORD_ID) ?: -1L
            DetailScreen(
                container = container,
                recordId = recordId,
                onBack = { navController.popBackStack() },
                onEdit = { navController.navigate(Routes.edit(recordId)) },
                onPrintThermal = { navController.navigate(Routes.printer(recordId)) }
            )
        }

        composable(
            route = Routes.PRINTER,
            arguments = listOf(
                navArgument(Routes.ARG_RECORD_ID) {
                    type = NavType.LongType
                    defaultValue = -1L
                }
            )
        ) { entry ->
            val recordId = entry.arguments?.getLong(Routes.ARG_RECORD_ID) ?: -1L
            PrinterScreen(
                container = container,
                singleRecordId = recordId,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                container = container,
                onBack = { navController.popBackStack() }
            )
        }
    }
}