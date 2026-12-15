package id.guiltyears

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeScreen()
                }
            }
        }
    }
}

@Composable
private fun HomeScreen() {
    // Proves the Rust core is reachable through the JNI boundary.
    val coreVersion = remember {
        runCatching { CoreBridge.coreVersion() }.getOrDefault("unavailable")
    }
    Column(modifier = Modifier.padding(24.dp)) {
        Text(text = "GuiltyEars", style = MaterialTheme.typography.headlineLarge)
        Text(
            text = "Rust core: $coreVersion",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = "Search, library and player UI land next; " +
                "playback runs in PlaybackService (Media3).",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
