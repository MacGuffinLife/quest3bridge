package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.LauncherViewModel
import com.example.ui.QuestBridgeApp
import com.example.ui.theme.QuestBridgeTheme

class MainActivity : ComponentActivity() {

    private var launcherViewModel: LauncherViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            QuestBridgeTheme {
                val vm: LauncherViewModel = viewModel()
                launcherViewModel = vm
                QuestBridgeApp(viewModel = vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        launcherViewModel?.refreshEnvironment()
    }
}
