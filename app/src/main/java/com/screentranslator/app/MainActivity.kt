package com.screentranslator.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.screentranslator.app.ui.HomeScreen
import com.screentranslator.app.ui.HomeViewModel
import com.screentranslator.app.ui.theme.ScreenTranslatorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ScreenTranslatorTheme {
                val homeViewModel: HomeViewModel = viewModel()
                HomeScreen(viewModel = homeViewModel)
            }
        }
    }
}
