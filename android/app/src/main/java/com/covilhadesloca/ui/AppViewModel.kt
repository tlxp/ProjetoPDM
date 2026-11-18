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
    var sortBy by mutableStateOf(SortBy.DURATION)
        private set
    var results by mutableStateOf<ResultsState>(ResultsState.Idle)
        private set
    var selected by mutableStateOf<RouteOption?>(null)
        private set

    val recents = mutableStateListOf<RecentSearch>()

    private val prefs = app.getSharedPreferences("covilha_desloca", Context.MODE_PRIVATE)

    init {
        loadRecents()
        viewModelScope.launch { runCatching { repository.warmUp() } }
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
