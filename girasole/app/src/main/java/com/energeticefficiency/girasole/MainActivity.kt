package com.energeticefficiency.girasole

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.energeticefficiency.fortis.core.ConnectionConfig
import com.energeticefficiency.girasole.domain.Place
import com.energeticefficiency.girasole.domain.WeatherClient
import com.energeticefficiency.girasole.ui.GirasoleApp
import com.energeticefficiency.girasole.ui.GirasoleTheme

class MainActivity : ComponentActivity() {
    private val viewModel: PlantViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (BuildConfig.DEBUG && savedInstanceState == null) applyDebugExtras()
        RecordWorker.schedule(this)
        setContent { GirasoleTheme { GirasoleApp(viewModel) } }
    }

    /** Debug builds only: preset the plant from adb (used by the emulator test in CI). */
    private fun applyDebugExtras() {
        intent.getStringExtra("weather")?.let { viewModel.weather = WeatherClient(it, it) }
        val host = intent.getStringExtra("host")
        val config = when {
            intent.getStringExtra("demo") != null -> ConnectionConfig(host = "demo", demo = true)
            host != null -> ConnectionConfig(host = host, loggerSerial = intent.getStringExtra("serial")?.toLongOrNull() ?: 0)
            else -> return
        }
        viewModel.register(
            config,
            Plant(
                "Casa di prova", 6.0, Place("Roma", "Lazio", 41.89, 12.51),
                remoteHost = intent.getStringExtra("remote_host").orEmpty(),
                remotePort = intent.getStringExtra("remote_port")?.toIntOrNull() ?: 8899,
            ),
        )
    }

    override fun onStart() {
        super.onStart()
        viewModel.onStart()
    }

    override fun onStop() {
        viewModel.onStop()
        super.onStop()
    }
}
