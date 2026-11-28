package dev.vanta.tuner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels

/**
 * Debug-only host used by the JVM screenshot tests. It renders the real
 * VantaRoot with deterministic data; it is not shipped in the release APK.
 */
class ScreenshotActivity : ComponentActivity() {
    private val vm: VantaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        VantaViewModel.previewMode = true
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        vm.seedPreview(pendingMode)
        setContent { VantaRoot(vm) }
    }

    companion object {
        @Volatile
        var pendingMode: PreviewMode = PreviewMode.CONSOLE
    }
}
