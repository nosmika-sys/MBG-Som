package com.mbgsom.caixa

import android.Manifest
import android.app.Application
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.mbgsom.caixa.ui.App

class CaixaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Caixa.iniciar(this)
    }
}

class MainActivity : ComponentActivity() {

    private val pedirPermissoes = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res -> if (res.values.all { it }) Caixa.conectar() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val perms = if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        pedirPermissoes.launch(perms)

        setContent {
            MbgTheme { App() }
        }
    }
}

@Composable
fun MbgTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF00DCFF),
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
