package dev.phonethis

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.phonethis.ui.HomeScreen
import dev.phonethis.ui.PhoneThisTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PhoneThisTheme {
                HomeScreen()
            }
        }
    }
}
