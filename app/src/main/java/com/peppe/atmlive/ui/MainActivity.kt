package com.peppe.atmlive.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.lifecycleScope
import com.peppe.atmlive.ui.theme.AtmTheme
import com.peppe.atmlive.widget.AtmWidget
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val openStop = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        openStop.value = intent?.getStringExtra(EXTRA_STOP)
        setContent {
            AtmTheme {
                AtmApp(openStop = openStop.value, onStopOpened = { openStop.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_STOP)?.let { openStop.value = it }
    }

    override fun onStop() {
        super.onStop()
        // Tieni il widget allineato a preferenze e permessi appena cambiati
        lifecycleScope.launch { runCatching { AtmWidget().updateAll(applicationContext) } }
    }

    companion object {
        const val EXTRA_STOP = "stop_code"
    }
}
