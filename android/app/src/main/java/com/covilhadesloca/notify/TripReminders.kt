package com.covilhadesloca.notify

import android.content.Context
import com.covilhadesloca.data.PREFS_NAME
import com.covilhadesloca.data.Settings
import org.json.JSONArray
import org.json.JSONObject

/** Uma viagem para a qual o utilizador pediu avisos (horas em milissegundos). */
data class WatchedTrip(
    val key: String,
    val label: String,        // "CP · 13:15 · Lisboa → UBI"
    val departureAt: Long,
    val arrivalAt: Long,
    val transfers: List<Transfer>,
    val lastService: Boolean = false, // aviso do "último transporte do dia"
) {
    data class Transfer(val at: Long, val text: String)
}

/** Um aviso concreto, derivado de uma viagem e das definições atuais. */
data class Reminder(val id: Int, val tripKey: String, val at: Long, val title: String, val text: String)

object TripStore {
    private const val KEY = "watchedTrips"

    fun load(context: Context): List<WatchedTrip> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY, "[]")
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                val t = o.getJSONArray("transfers")
                WatchedTrip(
                    o.getString("key"), o.getString("label"), o.getLong("dep"), o.getLong("arr"),
                    (0 until t.length()).map { j ->
                        WatchedTrip.Transfer(t.getJSONObject(j).getLong("at"), t.getJSONObject(j).getString("text"))
                    },
                    o.optBoolean("last"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, trips: List<WatchedTrip>) {
        val array = JSONArray()
        trips.forEach { trip ->
            val transfers = JSONArray()
            trip.transfers.forEach { transfers.put(JSONObject().put("at", it.at).put("text", it.text)) }
            array.put(
                JSONObject().put("key", trip.key).put("label", trip.label).put("dep", trip.departureAt)
                    .put("arr", trip.arrivalAt).put("transfers", transfers).put("last", trip.lastService),
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }
}

/** Identificador estável de um aviso: viagem + tipo (0 partida, 1 chegada, 10+ transbordos). */
fun reminderId(tripKey: String, slot: Int): Int = "$tripKey#$slot".hashCode()

private const val MINUTE = 60_000L
private const val TRANSFER_LEAD = 3 * MINUTE
private const val ARRIVAL_LEAD = 5 * MINUTE

/** Avisos futuros que resultam das viagens guardadas e das definições. */
fun remindersFor(trips: List<WatchedTrip>, settings: Settings, now: Long): List<Reminder> {
    val out = mutableListOf<Reminder>()
    trips.forEach { trip ->
        fun add(slot: Int, at: Long, title: String, text: String) {
            if (at > now) out += Reminder(reminderId(trip.key, slot), trip.key, at, title, text)
        }
        val lead = settings.leadMinutes
        if (trip.lastService) {
            if (settings.notifyLastService) {
                val at = maxOf(trip.departureAt - lead * MINUTE, now + 5_000)
                if (trip.departureAt > now) add(0, at, "Último transporte do dia", trip.label)
            }
            return@forEach
        }
        if (settings.notifyBefore && trip.departureAt > now) {
            val planned = trip.departureAt - lead * MINUTE
            // Se já faltar menos do que a antecedência escolhida, avisa logo.
            val at = maxOf(planned, now + 5_000)
            val remaining = ((trip.departureAt - at + MINUTE - 1) / MINUTE).toInt()
            add(0, at, "Sai daqui a $remaining min", trip.label)
        }
        if (settings.notifyTransfer) {
            trip.transfers.forEachIndexed { i, t -> add(10 + i, t.at - TRANSFER_LEAD, "Transbordo em breve", t.text) }
        }
        if (settings.notifyArrival) add(1, trip.arrivalAt - ARRIVAL_LEAD, "Estás quase a chegar", trip.label)
    }
    return out.sortedBy { it.at }
}
