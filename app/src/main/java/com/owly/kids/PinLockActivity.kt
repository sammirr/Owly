package com.owly.kids

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Full-screen PIN gate. The BlockerService launches it when the child tries to
 * uninstall Owly, stop it, deactivate its admin, or toggle its accessibility.
 * The correct parent PIN grants a short grace window to make changes; the child
 * can't get past it.
 */
class PinLockActivity : ComponentActivity() {

    private fun prefs(): android.content.SharedPreferences =
        getSharedPreferences("owly", Context.MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep the PIN out of screenshots and the Recents preview.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        // Back press: leave to the home screen instead of revealing the guarded page.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { goHome() }
        })

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = OwlyTeal, background = OwlyBg, surface = OwlySurface)) {
                OwlBackground {
                    PinGate(
                        storedPin = prefs().getString("protect_pin", "") ?: "",
                        onSuccess = {
                            // 2-minute grace to make changes, then protection resumes.
                            prefs().edit().putLong("protect_grace_until", System.currentTimeMillis() + 120_000).apply()
                            finish()
                        },
                        onCancel = { goHome() }
                    )
                }
            }
        }
    }

    private fun goHome() {
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {}
        finish()
    }
}

@Composable
private fun PinGate(storedPin: String, onSuccess: () -> Unit, onCancel: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("🔒", fontSize = 48.sp)
        Spacer(Modifier.height(14.dp))
        Text(s("Owly PIN-i", "Owly PIN"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(s("Bu dəyişikliyi etmək üçün Owly PIN-ini daxil et.", "Enter the Owly PIN to make this change."),
            color = OwlyMut, fontSize = 14.sp)
        Spacer(Modifier.height(22.dp))

        OutlinedTextField(
            value = input,
            onValueChange = { input = it.take(32); error = false },
            singleLine = true,
            isError = error,
            label = { Text("PIN / parol") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )
        if (error) {
            Spacer(Modifier.height(8.dp))
            Text(s("PIN yanlışdır", "Wrong PIN"), color = Color(0xFFF87171), fontSize = 13.sp)
        }

        Spacer(Modifier.height(22.dp))
        Button(
            onClick = {
                if (input.isNotEmpty() && input == storedPin) onSuccess() else error = true
            },
            enabled = input.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) { Text(s("Təsdiq et", "Confirm"), fontWeight = FontWeight.Bold) }

        Spacer(Modifier.height(10.dp))
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
            Text(s("Ləğv et", "Cancel"), color = OwlyMut)
        }
    }
}
