package com.covilhadesloca.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: return
        val id = intent.getIntExtra("id", 0)
        ReminderScheduler.show(context, id, title, intent.getStringExtra("text").orEmpty())
        ReminderScheduler.markFired(context, id)
    }
}

/** Os alarmes perdem-se quando o telemóvel reinicia: voltam a ser agendados aqui. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) ReminderScheduler.sync(context)
    }
}
