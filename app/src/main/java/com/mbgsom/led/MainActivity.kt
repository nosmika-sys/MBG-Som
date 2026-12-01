package com.mbgsom.led

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.mbgsom.led.ui.App

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MbgTheme {
                App()
            }
        }
    }
}

@Composable
fun MbgTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF00C2FF),
            onPrimary = Color(0xFF00141C),
            secondary = Color(0xFFFF2D95),
            background = Color(0xFF0E0E12),
            surface = Color(0xFF17171D),
            surfaceVariant = Color(0xFF22222A),
            surfaceContainer = Color(0xFF17171D),
        ),
        content = content,
    )
}
