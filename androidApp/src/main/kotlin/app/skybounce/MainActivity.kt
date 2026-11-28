package app.skybounce

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.skybounce.platform.AndroidPlatform
import app.skybounce.platform.AppBack
import app.skybounce.render.RenderDebug

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AndroidPlatform.appContext = applicationContext
        RenderDebug.skip = intent?.getIntExtra("skip", 0) ?: 0 // performance diagnostics only

        // Back leaves a menu or pauses a run first; from the main menu it leaves the app as usual.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (AppBack.handler?.invoke() == true) return
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })

        setContent {
            App()
        }
    }
}
