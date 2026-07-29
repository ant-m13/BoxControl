package io.github.antm13.boxcontrol

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.antm13.boxcontrol.ui.BoxControlApp
import io.github.antm13.boxcontrol.ui.BoxControlViewModel
import io.github.antm13.boxcontrol.ui.theme.BoxControlTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BoxControlTheme {
                val viewModel: BoxControlViewModel = viewModel()
                BoxControlApp(viewModel)
            }
        }
    }
}

