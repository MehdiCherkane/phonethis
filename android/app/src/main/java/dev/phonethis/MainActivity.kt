package dev.phonethis

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.phonethis.ui.HomeScreen
import dev.phonethis.ui.PhoneThisTheme
import dev.phonethis.updates.AppUpdates

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        (application as PhoneThisApp).graph.visible.value = true
    }

    override fun onStop() {
        val app = application as PhoneThisApp
        app.graph.visible.value = false
        if (!isChangingConfigurations) app.updates.onBackground()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent {
            PhoneThisTheme {
                HomeScreen(openUpdates = intent.action == AppUpdates.OPEN_UPDATES)
            }
        }
    }
}
