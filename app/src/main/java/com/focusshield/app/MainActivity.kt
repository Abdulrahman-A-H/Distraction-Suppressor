package com.focusshield.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.focusshield.app.ui.navigation.FocusNavHost
import com.focusshield.app.ui.takebreak.TakeBreakLockActivity
import com.focusshield.app.ui.theme.FocusShieldTheme
import kotlinx.coroutines.launch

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

    override fun onResume() {
        super.onResume()
        val container = (application as FocusShieldApp).container
        lifecycleScope.launch {
            if (container.takeBreakStore.getSnapshot().isCurrentlyLocked()) {
                startActivity(
                    Intent(this@MainActivity, TakeBreakLockActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                )
            }
        }
    }
}
