package com.example.coworking

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import com.example.coworking.auth.AuthActivity
import com.example.coworking.supabase.AuthHelper
import com.example.coworking.ui.theme.CoworkingTheme
import com.example.coworking.ui.theme.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AdminActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    moveTaskToBack(true)
                }
            }
        )
        lifecycleScope.launch {
            val sessionOk = withContext(Dispatchers.IO) { AuthHelper.restoreSession() }
            if (!sessionOk) {
                AuthHelper.signOut()
                startActivity(
                    Intent(this@AdminActivity, AuthActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    }
                )
                finish()
            }
        }
        setContent {
            val ctx = LocalContext.current
            var themeMode by remember { mutableStateOf(ThemePreference.get(ctx)) }
            CoworkingTheme(themeMode = themeMode) {
                AdminScreen(
                    themeMode = themeMode,
                    onThemeModeChange = { new ->
                        themeMode = new
                        ThemePreference.set(ctx, new)
                    },
                    onSignOut = {
                        lifecycleScope.launch {
                            AuthHelper.signOut()
                            startActivity(Intent(this@AdminActivity, AuthActivity::class.java))
                            finish()
                        }
                    }
                )
            }
        }
    }
}

