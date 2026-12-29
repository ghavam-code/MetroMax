package ir.metromax.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.ui.diagnostics.DiagnosticsScreen
import ir.metromax.ui.theme.MetroTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Capture only an isolated Admin diagnostics screen, with no user account or real trip. */
class DiagnosticsPreviewTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun preview() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("updatePage") == "gps" &&
            android.os.Build.MODEL.contains("sdk"))
        val vm = ViewModelProvider(rule.activity)[MainViewModel::class.java]
        rule.setContent { MetroTheme { DiagnosticsScreen(vm) } }
        rule.waitForIdle()
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        rule.activity.openFileOutput("gps-preview.png", 0).use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
