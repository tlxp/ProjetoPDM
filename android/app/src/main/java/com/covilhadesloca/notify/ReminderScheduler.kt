package com.covilhadesloca.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.covilhadesloca.MainActivity
import com.covilhadesloca.R
import com.covilhadesloca.data.PREFS_NAME
import com.covilhadesloca.data.Settings

/** Agenda os avisos no AlarmManager e mostra as notificações (tudo local, sem servidor). */
object ReminderScheduler {
    private const val CHANNEL = "viagens"
    private const val IDS_KEY = "alarmIds"
    private const val FIRED_KEY = "firedIds"

    /** Regista um aviso já mostrado, para não voltar a ser agendado. */
    fun markFired(context: Context, id: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val fired = prefs.getStringSet(FIRED_KEY, emptySet()).orEmpty() + id.toString()
        prefs.edit().putStringSet(FIRED_KEY, fired).apply()
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Cancela tudo e volta a agendar a partir das viagens guardadas; limpa viagens já terminadas. */
    fun sync(context: Context, settings: Settings = Settings(context)): List<Reminder> {
        val now = System.currentTimeMillis()
        val trips = TripStore.load(context).filter { maxOf(it.arrivalAt, it.departureAt) > now }
        TripStore.save(context, trips)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        prefs.getStringSet(IDS_KEY, emptySet()).orEmpty().forEach { id ->
            alarms.cancel(pending(context, id.toInt(), "", ""))
        }
        // Esquece os avisos disparados de viagens que já não existem (podem voltar a ser pedidas).
        val stillRelevant = trips.flatMap { trip -> (0..30).map { reminderId(trip.key, it).toString() } }.toSet()
        val fired = prefs.getStringSet(FIRED_KEY, emptySet()).orEmpty().filter { it in stillRelevant }.toSet()
        val reminders = remindersFor(trips, settings, now).filterNot { it.id.toString() in fired }
        reminders.forEach { r ->
            val intent = pending(context, r.id, r.title, r.text)
            val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
            if (exact) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, intent)
            } else {
                // Sem permissão de alarmes exatos o Android pode atrasar o aviso alguns minutos.
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, intent)
            }
        }
        prefs.edit()
            .putStringSet(IDS_KEY, reminders.map { it.id.toString() }.toSet())
            .putStringSet(FIRED_KEY, fired)
            .apply()
        return reminders
    }

    private fun pending(context: Context, id: Int, title: String, text: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra("id", id).putExtra("title", title).putExtra("text", text)
        return PendingIntent.getBroadcast(
            context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun show(context: Context, id: Int, title: String, text: String) {
        if (!canNotify(context)) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Avisos de viagem", NotificationManager.IMPORTANCE_HIGH),
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(id, notification)
    }
}
