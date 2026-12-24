package com.energeticefficiency.fortis

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.energeticefficiency.fortis.core.ConnectionConfig
import com.energeticefficiency.fortis.core.DataSource
import com.energeticefficiency.fortis.core.TransportKind
import com.energeticefficiency.fortis.ui.FortisApp
import com.energeticefficiency.fortis.ui.FortisTheme

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (BuildConfig.DEBUG && savedInstanceState == null) applyDebugExtras()
        AlarmWorker.createChannel(this)
        AlarmWorker.schedule(this)
        setContent {
            FortisTheme {
                FortisApp(viewModel)
            }
        }
    }

    /** Debug builds only: preset the connection from adb (used by the CI emulator smoke test). */
    private fun applyDebugExtras() {
        if (intent.getStringExtra("demo") != null) {
            viewModel.saveAndConnect(ConnectionConfig(host = "demo", demo = true))
            return
        }
        intent.getStringExtra("ha_url")?.let { url ->
            viewModel.saveAndConnect(
                ConnectionConfig(source = DataSource.HOME_ASSISTANT, haUrl = url, haToken = intent.getStringExtra("ha_token").orEmpty()),
            )
            return
        }
        val host = intent.getStringExtra("host") ?: return
        val kind = intent.getStringExtra("kind")?.let { TransportKind.valueOf(it) } ?: TransportKind.SOLARMAN
        viewModel.saveAndConnect(
            ConnectionConfig(
                kind = kind,
                host = host,
                port = intent.getStringExtra("port")?.toIntOrNull() ?: kind.defaultPort,
                loggerSerial = intent.getStringExtra("serial")?.toLongOrNull() ?: 0,
                slave = intent.getStringExtra("slave")?.toIntOrNull() ?: 1,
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
