package com.boxcontrol

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.boxcontrol.ui.BoxControlApp
import com.boxcontrol.ui.BoxControlViewModel
import com.boxcontrol.ui.theme.BoxControlTheme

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

