package com.example.coworking.auth

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import com.example.coworking.AdminActivity
import com.example.coworking.MainActivity
import com.example.coworking.supabase.AuthHelper
import com.example.coworking.supabase.SupabaseClient
import com.example.coworking.ui.theme.CoworkingTheme
import com.example.coworking.ui.theme.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AuthActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Инициализация Supabase на главном потоке (требуется для GoTrue Lifecycle)
        SupabaseClient.client

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    moveTaskToBack(true)
                }
            }
        )

        setContent {
            val ctx = LocalContext.current
            val themeMode = remember { ThemePreference.get(ctx) }
            CoworkingTheme(themeMode = themeMode) {
                var showAuth by remember { mutableStateOf<Boolean?>(null) }
                var passwordResetMode by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    val recovery = withContext(Dispatchers.IO) {
                        runCatching { AuthHelper.handleAuthDeeplink(intent) }.getOrDefault(false)
                    }
                    if (recovery) {
                        passwordResetMode = true
                        showAuth = true
                    } else {
                        showAuth = withContext(Dispatchers.IO) {
                            !AuthHelper.restoreSession()
                        }
                    }
                }

                LaunchedEffect(showAuth, passwordResetMode) {
                    if (showAuth == false && !passwordResetMode) {
                        val role = AuthHelper.getCurrentUserRole()
                        val target = if (role == "location_admin") {
                            AdminActivity::class.java
                        } else {
                            MainActivity::class.java
                        }
                        startActivity(Intent(this@AuthActivity, target))
                        finish()
                    }
                }

                when (showAuth) {
                    null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    true -> AuthScreen(
                        passwordResetMode = passwordResetMode,
                        onPasswordResetComplete = {
                            passwordResetMode = false
                            lifecycleScope.launch {
                                delay(300)
                                withContext(Dispatchers.Main) {
                                    val role = AuthHelper.getCurrentUserRole()
                                    val target = if (role == "location_admin") {
                                        AdminActivity::class.java
                                    } else {
                                        MainActivity::class.java
                                    }
                                    startActivity(Intent(this@AuthActivity, target))
                                    finish()
                                }
                            }
                        },
                        onAuthSuccess = {
                            lifecycleScope.launch {
                                delay(400)
                                withContext(Dispatchers.Main) {
                                    val role = AuthHelper.getCurrentUserRole()
                                    val target = if (role == "location_admin") {
                                        AdminActivity::class.java
                                    } else {
                                        MainActivity::class.java
                                    }
                                    startActivity(Intent(this@AuthActivity, target))
                                    finish()
                                }
                            }
                        }
                    )
                    false -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        lifecycleScope.launch {
            val recovery = withContext(Dispatchers.IO) {
                runCatching { AuthHelper.handleAuthDeeplink(intent) }.getOrDefault(false)
            }
            if (recovery) {
                recreate()
            }
        }
    }
}
