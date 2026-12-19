package com.mudlog

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.mudlog.ui.nav.AppNavHost
import com.mudlog.ui.theme.MudLogTheme

/** 唯一的 Activity，全部界面由 Compose 承载 */
class MainActivity : ComponentActivity() {

    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        appContainer = (application as MudLogApp).container
        val container = appContainer

        setContent {
            MudLogTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavHost(container = container)
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        try { appContainer.backupManager.backupAsync() } catch (e: Exception) { }
    }
}