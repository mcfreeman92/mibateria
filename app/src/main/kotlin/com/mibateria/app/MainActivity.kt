package com.mibateria.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mibateria.app.ui.AppRoot
import com.mibateria.app.ui.BatteryViewModel
import com.mibateria.app.ui.theme.MiBateriaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as MiBateriaApp
        setContent {
            MiBateriaTheme {
                val vm: BatteryViewModel = viewModel(factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = BatteryViewModel(app) as T
                })
                AppRoot(vm)
            }
        }
    }
}
