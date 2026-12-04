package com.covilhadesloca.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.covilhadesloca.notify.ReminderScheduler

/** Devolve uma função que corre a ação depois de garantir a permissão de notificações (Android 13+). */
@Composable
fun rememberNotificationGate(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            pending?.invoke()
        } else {
            Toast.makeText(context, "Sem permissão não é possível enviar avisos.", Toast.LENGTH_LONG).show()
        }
        pending = null
    }
    return { action ->
        if (ReminderScheduler.canNotify(context)) {
            action()
        } else {
            pending = action
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
