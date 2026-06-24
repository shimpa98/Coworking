package com.example.coworking.auth

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.example.coworking.supabase.AuthErrorMapper
import com.example.coworking.supabase.AuthHelper
import com.example.coworking.supabase.SupabaseClient
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    passwordResetMode: Boolean = false,
    onPasswordResetComplete: () -> Unit = onAuthSuccess
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isLoginMode by remember { mutableStateOf(true) }
    var isLoading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var emailFormatError by remember { mutableStateOf(false) }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun clearError() {
        error = null
        emailFormatError = false
    }

    fun clearInfo() {
        infoMessage = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = when {
                passwordResetMode -> "Новый пароль"
                isLoginMode -> "Вход"
                else -> "Регистрация"
            },
            style = MaterialTheme.typography.headlineMedium
        )
        Spacer(Modifier.height(24.dp))

        if (passwordResetMode) {
            Text(
                text = "Введите новый пароль для вашего аккаунта.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = newPassword,
                onValueChange = { newPassword = it; clearError(); clearInfo() },
                label = { Text("Новый пароль") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                isError = error != null,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it; clearError(); clearInfo() },
                label = { Text("Повторите пароль") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                isError = error != null,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
        OutlinedTextField(
            value = email,
            onValueChange = { email = it; clearError(); clearInfo() },
            label = { Text("Email") },
            singleLine = true,
            isError = emailFormatError || error != null,
            supportingText = if (emailFormatError) {
                { Text(AuthErrorMapper.INVALID_EMAIL_MESSAGE) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it; clearError(); clearInfo() },
            label = { Text("Пароль") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            isError = error != null,
            modifier = Modifier.fillMaxWidth()
        )

        if (isLoginMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = {
                        clearInfo()
                        val emailValue = email.trim()
                        if (emailValue.isBlank()) {
                            emailFormatError = false
                            error = "Укажите email, на который зарегистрирован аккаунт"
                            return@TextButton
                        }
                        if (!AuthErrorMapper.isValidEmail(emailValue)) {
                            emailFormatError = true
                            error = AuthErrorMapper.INVALID_EMAIL_MESSAGE
                            return@TextButton
                        }
                        isLoading = true
                        error = null
                        scope.launch {
                            AuthHelper.resetPassword(emailValue).fold(
                                onSuccess = {
                                    clearError()
                                    infoMessage = AuthErrorMapper.PASSWORD_RESET_SENT_MESSAGE
                                },
                                onFailure = { e ->
                                    clearInfo()
                                    error = e.message ?: "Не удалось отправить письмо"
                                }
                            )
                            isLoading = false
                        }
                    },
                    enabled = !isLoading
                ) {
                    Text("Забыли пароль?")
                }
            }
        }
        }

        AnimatedVisibility(
            visible = infoMessage != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            infoMessage?.let { msg ->
                Spacer(Modifier.height(16.dp))
                AuthFeedbackSurface(
                    message = msg,
                    isError = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        AnimatedVisibility(
            visible = error != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            error?.let { msg ->
                Spacer(Modifier.height(16.dp))
                AuthFeedbackSurface(
                    message = msg,
                    isError = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        Button(
            onClick = {
                if (passwordResetMode) {
                    clearInfo()
                    if (newPassword.length < 6) {
                        error = "Пароль не короче 6 символов"
                        return@Button
                    }
                    if (newPassword != confirmPassword) {
                        error = "Пароли не совпадают"
                        return@Button
                    }
                    isLoading = true
                    error = null
                    scope.launch {
                        AuthHelper.updatePassword(newPassword).fold(
                            onSuccess = {
                                clearError()
                                infoMessage = "Пароль обновлён. Входим в приложение…"
                                onPasswordResetComplete()
                            },
                            onFailure = { e ->
                                clearInfo()
                                error = e.message ?: "Не удалось обновить пароль"
                            }
                        )
                        isLoading = false
                    }
                    return@Button
                }
                if (email.isBlank() || password.isBlank()) {
                    clearInfo()
                    error = "Заполните email и пароль"
                    return@Button
                }
                val emailValue = email.trim()
                if (!isLoginMode && !AuthErrorMapper.isValidEmail(emailValue)) {
                    clearInfo()
                    emailFormatError = true
                    error = AuthErrorMapper.INVALID_EMAIL_MESSAGE
                    return@Button
                }
                if (!isLoginMode && password.length < 6) {
                    clearInfo()
                    error = "Пароль не короче 6 символов"
                    return@Button
                }
                isLoading = true
                error = null
                infoMessage = null
                scope.launch {
                    try {
                        val emailValue = email.trim()
                        val passwordValue = password
                        if (emailValue.isBlank() || passwordValue.isBlank()) {
                            error = "Заполните email и пароль"
                            return@launch
                        }
                        if (!isLoginMode && !AuthErrorMapper.isValidEmail(emailValue)) {
                            emailFormatError = true
                            error = AuthErrorMapper.INVALID_EMAIL_MESSAGE
                            return@launch
                        }
                        val result = if (isLoginMode) {
                            AuthHelper.signIn(emailValue, passwordValue)
                        } else {
                            AuthHelper.signUp(emailValue, passwordValue)
                        }
                        result.fold(
                            onSuccess = {
                                if (isLoginMode) {
                                    onAuthSuccess()
                                } else {
                                    clearError()
                                    infoMessage =
                                        "Регистрация прошла. Подтвердите email по ссылке из письма, затем войдите."
                                    isLoginMode = true
                                }
                            },
                            onFailure = { e ->
                                clearInfo()
                                error = AuthErrorMapper.fromThrowable(
                                    e,
                                    isLogin = isLoginMode
                                )
                            }
                        )
                    } catch (e: Exception) {
                        clearInfo()
                        error = AuthErrorMapper.fromThrowable(
                            e,
                            isLogin = isLoginMode
                        )
                    } finally {
                        isLoading = false
                    }
                }
            },
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    when {
                        passwordResetMode -> "Сохранить пароль"
                        isLoginMode -> "Войти"
                        else -> "Зарегистрироваться"
                    }
                )
            }
        }

        if (!passwordResetMode) {
        Spacer(Modifier.height(16.dp))

        TextButton(onClick = { isLoginMode = !isLoginMode; clearError(); clearInfo() }) {
            Text(
                if (isLoginMode)
                    "Нет аккаунта? Зарегистрироваться"
                else
                    "Уже есть аккаунт? Войти"
            )
        }

        val googleSignInClient = remember(activity) {
            activity?.let {
                GoogleSignIn.getClient(
                    it,
                    GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestIdToken(SupabaseClient.GOOGLE_WEB_CLIENT_ID)
                        .requestEmail()
                        .build()
                )
            }
        }

        val googleLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                isLoading = true
                val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                task.addOnSuccessListener { account ->
                    account.idToken?.let { token ->
                        scope.launch {
                            AuthHelper.signInWithGoogle(token).fold(
                                onSuccess = { onAuthSuccess() },
                                onFailure = { e ->
                                    clearInfo()
                                    error = AuthErrorMapper.fromThrowable(e, isLogin = true)
                                    isLoading = false
                                }
                            )
                        }
                    } ?: run {
                        clearInfo()
                        error = "Не удалось получить токен Google. Обновите Google Play Services и попробуйте снова."
                        isLoading = false
                    }
                }
                task.addOnFailureListener {
                    clearInfo()
                    error = AuthErrorMapper.fromThrowable(it, isLogin = true)
                    isLoading = false
                }
            }
        }

        if (activity != null && !SupabaseClient.GOOGLE_WEB_CLIENT_ID.startsWith("YOUR_")) {
            Spacer(Modifier.height(24.dp))
            OutlinedButton(
                onClick = {
                    error = null
                    infoMessage = null
                    googleSignInClient?.signInIntent?.let { googleLauncher.launch(it) }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Войти через Google")
            }
        }
        }
    }
}

@Composable
private fun AuthFeedbackSurface(
    message: String,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val container = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val onContainer = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = container,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (isError) Icons.Outlined.ErrorOutline else Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = onContainer
            )
            Text(
                text = message,
                color = onContainer,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
