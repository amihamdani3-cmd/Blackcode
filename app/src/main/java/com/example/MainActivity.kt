package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.security.configureAppCheck
import com.example.ui.MainViewModel
import com.example.ui.navigation.BlaakSeekTerminalApp
import com.example.ui.theme.BlaakSeekTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory Step 1: Configure Firebase App Check with launch intent before setContent / ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        val appContainer = (application as BlaakSeekApplication).container

        setContent {
            BlaakSeekTheme {
                val vm: MainViewModel = viewModel(factory = MainViewModel.Factory(appContainer))
                BlaakSeekTerminalApp(viewModel = vm)
            }
        }
    }
}
