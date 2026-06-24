package com.example.coworking

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.activity.ComponentActivity
import com.example.coworking.notifications.NotificationHelper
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
import com.example.coworking.supabase.SupabaseClient
import com.example.coworking.notifications.NotificationPrefs
import com.example.coworking.notifications.ReminderScheduler
import com.example.coworking.ui.theme.CoworkingTheme
import com.example.coworking.ui.theme.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    1001
                )
            }
        }
        ReminderScheduler.schedule(applicationContext)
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
            var themeMode by remember { mutableStateOf(ThemePreference.get(ctx)) }
            CoworkingTheme(themeMode = themeMode) {
                MainScreen(
                    themeMode = themeMode,
                    onThemeModeChange = { new ->
                        themeMode = new
                        ThemePreference.set(ctx, new)
                    },
                    onSignOut = {
                        lifecycleScope.launch {
                            NotificationPrefs.clearForSignOut(applicationContext)
                            AuthHelper.signOut()
                            startActivity(Intent(this@MainActivity, AuthActivity::class.java))
                            finish()
                        }
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                1001
            )
        }
        lifecycleScope.launch {
            val sessionOk = withContext(Dispatchers.IO) { AuthHelper.restoreSession() }
            if (!sessionOk) {
                AuthHelper.signOut()
                startActivity(
                    Intent(this@MainActivity, AuthActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    }
                )
                finish()
                return@launch
            }
            if (!NotificationHelper.canPost(applicationContext)) {
                Toast.makeText(
                    this@MainActivity,
                    "Включите уведомления для «Коворкинг» в настройках телефона",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                ReminderScheduler.runOnce(applicationContext)
            }
        }
    }
}
