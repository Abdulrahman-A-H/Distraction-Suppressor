package com.focusshield.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.focusshield.app.ui.navigation.FocusNavHost
import com.focusshield.app.ui.theme.FocusShieldTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as FocusShieldApp).container
        setContent {
            FocusShieldTheme {
                FocusNavHost(container = container)
            }
        }
    }
}
