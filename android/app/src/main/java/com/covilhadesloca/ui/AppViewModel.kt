package com.covilhadesloca.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.covilhadesloca.data.NetworkException
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.data.RecentSearch
import com.covilhadesloca.data.RouteOption
import com.covilhadesloca.data.SortBy
import com.covilhadesloca.data.TripMode
import com.covilhadesloca.data.Companies
import com.covilhadesloca.data.Departure
import com.covilhadesloca.data.Settings
import com.covilhadesloca.data.TransportMode
import com.covilhadesloca.data.formatClock
import com.covilhadesloca.data.minutesOf
import com.covilhadesloca.notify.Reminder
import com.covilhadesloca.notify.ReminderScheduler
import com.covilhadesloca.notify.TripStore
import com.covilhadesloca.notify.WatchedTrip
import java.time.ZonedDateTime
import com.covilhadesloca.data.createRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalTime

sealed interface ResultsState {
    data object Idle : ResultsState
    data object Loading : ResultsState
    data class Success(val options: List<RouteOption>) : ResultsState
    data object Empty : ResultsState
    data object Error : ResultsState
}

enum class Field { ORIGIN, DESTINATION }

/** Estado partilhado por todos os ecrãs (pesquisa atual, resultados, rota escolhida). */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = createRepository(app)
    private var searchJob: Job? = null

    var tripMode by mutableStateOf(TripMode.ARRIVE)
        private set
    var origin by mutableStateOf<Place?>(null)
        private set
    var destination by mutableStateOf<Place?>(null)
        private set
    var departure by mutableStateOf<LocalTime?>(null) // null = agora
        private set
    val settings = Settings(app)
    var sortBy by mutableStateOf(settings.defaultSort)
        private set

    var departuresBoard by mutableStateOf<List<Departure>>(emptyList())
        private set
    var reminders by mutableStateOf<List<Reminder>>(emptyList())
        private set
    var watchedKeys by mutableStateOf<Set<String>>(emptySet())
        private set
    var dataVersion by mutableStateOf("")
        private set
    var results by mutableStateOf<ResultsState>(ResultsState.Idle)
        private set
    var selected by mutableStateOf<RouteOption?>(null)
        private set

    val recents = mutableStateListOf<RecentSearch>()

    private val prefs = app.getSharedPreferences("covilha_desloca", Context.MODE_PRIVATE)

    init {
        loadRecents()
        refreshReminders()
        viewModelScope.launch {
            runCatching {
                repository.warmUp()
                departuresBoard = repository.departures()
                dataVersion = repository.dataVersion().orEmpty()
                checkScheduleUpdate()
                refreshLastService()
            }
        }
    }

    // Histórico guardado no telemóvel: "modo|origem|destino" por linha (só locais do catálogo).
    private fun loadRecents() {
        val byName = PlaceCatalog.all.associateBy { it.name }
        prefs.getString("recents", "").orEmpty().lines().forEach { line ->
            val p = line.split("|")
            if (p.size == 3) {
                val o = byName[p[1]]; val d = byName[p[2]]
                val mode = runCatching { TripMode.valueOf(p[0]) }.getOrNull()
                if (o != null && d != null && mode != null) recents.add(RecentSearch(o, d, mode))
            }
        }
    }

    private fun saveRecents() {
        val inCatalog = PlaceCatalog.all.map { it.name }.toSet()
        val text = recents
            .filter { it.origin.name in inCatalog && it.destination.name in inCatalog }
            .joinToString("\n") { "${it.mode.name}|${it.origin.name}|${it.destination.name}" }
        prefs.edit().putString("recents", text).apply()
    }

    fun changeTripMode(mode: TripMode) {
        if (mode == tripMode) return
        tripMode = mode
        origin = null
        destination = null
    }

    fun setPlace(field: Field, place: Place?) {
        if (field == Field.ORIGIN) origin = place else destination = place
    }

    fun swap() {
        val o = origin
        origin = destination
        destination = o
    }

    fun updateDeparture(time: LocalTime?) {
        departure = time
    }

    fun changeSort(s: SortBy) {
        sortBy = s
    }

    // ---- Definições -------------------------------------------------------------------

    fun changeDefaultSort(s: SortBy) {
        settings.defaultSort = s
        sortBy = s
    }

    fun clearHistory() {
        recents.clear()
        saveRecents()
        viewModelScope.launch { refreshLastService() }
    }

    /** Chamar depois de mudar qualquer opção de notificações. */
    fun notificationSettingsChanged() {
        refreshReminders()
        viewModelScope.launch { refreshLastService() }
    }

    // ---- Avisos -----------------------------------------------------------------------

    fun refreshReminders() {
        val context = getApplication<Application>()
        reminders = ReminderScheduler.sync(context, settings)
        watchedKeys = TripStore.load(context).map { it.key }.toSet()
    }

    fun tripKey(option: RouteOption): String =
        "${option.legs.first().fromStop}|${option.departureTime}|${option.legs.last().toStop}"

    /** Liga ou desliga os avisos de uma viagem. */
    fun toggleTripReminders(option: RouteOption) {
        val context = getApplication<Application>()
        val key = tripKey(option)
        val trips = TripStore.load(context).toMutableList()
        if (!trips.removeAll { it.key == key }) trips.add(watchedTrip(option, key))
        TripStore.save(context, trips)
        refreshReminders()
    }

    fun removeTrip(key: String) {
        val context = getApplication<Application>()
        TripStore.save(context, TripStore.load(context).filterNot { it.key == key })
        refreshReminders()
    }

    private fun watchedTrip(option: RouteOption, key: String): WatchedTrip {
        val startMinutes = minutesOf(option.departureTime)
        val departureAt = nextOccurrence(startMinutes)
        fun at(time: String) = departureAt + ((minutesOf(time) - startMinutes + 1440) % 1440) * 60_000L

        val rides = option.legs.filter { it.mode != TransportMode.WALK }
        val transfers = rides.zipWithNext().map { (previous, next) ->
            WatchedTrip.Transfer(
                at(previous.arrivalTime),
                "Sai em ${previous.toStop} e apanha ${legTitle(next)} às ${next.departureTime}.",
            )
        }
        val first = rides.firstOrNull() ?: option.legs.first()
        val company = Companies.forLeg(first)?.name ?: "A pé"
        val label = "$company · ${first.departureTime} · ${origin?.name ?: option.legs.first().fromStop} → " +
            (destination?.name ?: option.legs.last().toStop)
        return WatchedTrip(
            key, label, departureAt, departureAt + option.durationMinutes * 60_000L, transfers,
        )
    }

    /** Próximo instante (hoje ou amanhã) com aquela hora do dia. */
    private fun nextOccurrence(minuteOfDay: Int): Long {
        val now = ZonedDateTime.now()
        var target = now.toLocalDate().atStartOfDay(now.zone).plusMinutes(minuteOfDay.toLong())
        if (target.isBefore(now.minusMinutes(1))) target = target.plusDays(1)
        return target.toInstant().toEpochMilli()
    }

    /** "Último transporte do dia": para o percurso pesquisado mais recentemente. */
    private suspend fun refreshLastService() {
        val context = getApplication<Application>()
        val others = TripStore.load(context).filterNot { it.lastService }
        val recent = recents.firstOrNull()
        val minute = if (settings.notifyLastService && recent != null) {
            repository.lastDeparture(recent.origin, recent.destination)
        } else {
            null
        }
        val trips = if (minute != null && recent != null) {
            val at = nextOccurrence(minute)
            others + WatchedTrip(
                "last|${recent.origin.name}|${recent.destination.name}",
                "${formatClock(minute)} · ${recent.origin.name} → ${recent.destination.name}",
                at, at, emptyList(), lastService = true,
            )
        } else {
            others
        }
        TripStore.save(context, trips)
        refreshReminders()
    }

    /** "Horários atualizados": avisa quando os dados da app mudam e há viagens guardadas. */
    private fun checkScheduleUpdate() {
        if (dataVersion.isBlank()) return
        val previous = prefs.getString("dataVersion", null)
        prefs.edit().putString("dataVersion", dataVersion).apply()
        if (previous != null && previous != dataVersion && settings.notifyUpdates && recents.isNotEmpty()) {
            ReminderScheduler.show(
                getApplication(), 1, "Horários atualizados",
                "Há horários novos. Confirma as horas das tuas viagens.",
            )
        }
    }

    fun select(option: RouteOption) {
        selected = option
    }

    fun openRecent(r: RecentSearch) {
        tripMode = r.mode
        origin = r.origin
        destination = r.destination
    }

    /** Presets dos atalhos (ex.: "Camionagem" -> destino = Central de Camionagem). */
    fun presetDestination(place: Place) {
        tripMode = TripMode.ARRIVE
        destination = place
    }

    fun search() {
        val o = origin ?: return
        val d = destination ?: return
        searchJob?.cancel()
        results = ResultsState.Loading
        recents.removeAll { it.origin.name == o.name && it.destination.name == d.name }
        recents.add(0, RecentSearch(o, d, tripMode))
        if (recents.size > 8) recents.removeAt(recents.lastIndex)
        saveRecents()
        viewModelScope.launch { runCatching { refreshLastService() } }

        searchJob = viewModelScope.launch {
            results = try {
                val found = repository.search(o.coordinates, d.coordinates, departureParam(departure), sortBy)
                if (found.isEmpty()) ResultsState.Empty else ResultsState.Success(found)
            } catch (e: NetworkException) {
                ResultsState.Error
            }
        }
    }

    /** Local usado quando o utilizador escolhe "Localização atual". */
    fun currentLocationPlace(lat: Double, lng: Double): Place =
        Place("Localização atual", "", com.covilhadesloca.data.Coordinates(lat, lng))
}
