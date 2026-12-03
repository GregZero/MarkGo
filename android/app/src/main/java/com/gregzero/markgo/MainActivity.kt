package com.gregzero.markgo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.gregzero.markgo.ui.MarkGoApp
import com.gregzero.markgo.ui.theme.MarkGoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MarkGoTheme {
                MarkGoApp()
            }
        }
    }
}
