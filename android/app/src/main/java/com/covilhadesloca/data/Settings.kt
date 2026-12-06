package com.covilhadesloca.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode(val label: String) { LIGHT("Claro"), DARK("Escuro"), SYSTEM("Sistema") }

const val PREFS_NAME = "covilha_desloca"

/** Preferências do utilizador, guardadas no telemóvel e observáveis pela interface. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var themeState by mutableStateOf(
        runCatching { ThemeMode.valueOf(prefs.getString("theme", null) ?: "") }.getOrDefault(ThemeMode.LIGHT),
    )
    private var sortState by mutableStateOf(
        runCatching { SortBy.valueOf(prefs.getString("sort", null) ?: "") }.getOrDefault(SortBy.DURATION),
    )
    private var lessWalkingState by mutableStateOf(prefs.getBoolean("lessWalking", false))
    private var walkTimeState by mutableStateOf(prefs.getBoolean("showWalkTime", true))
    private var beforeState by mutableStateOf(prefs.getBoolean("nBefore", true))
    private var leadState by mutableStateOf(prefs.getInt("nLead", 15))
    private var transferState by mutableStateOf(prefs.getBoolean("nTransfer", true))
    private var arrivalState by mutableStateOf(prefs.getBoolean("nArrival", false))
    private var lastState by mutableStateOf(prefs.getBoolean("nLast", false))
    private var updatesState by mutableStateOf(prefs.getBoolean("nUpdates", true))

    var theme: ThemeMode
        get() = themeState
        set(v) { themeState = v; prefs.edit().putString("theme", v.name).apply() }
    var defaultSort: SortBy
        get() = sortState
        set(v) { sortState = v; prefs.edit().putString("sort", v.name).apply() }
    var lessWalking: Boolean
        get() = lessWalkingState
        set(v) { lessWalkingState = v; prefs.edit().putBoolean("lessWalking", v).apply() }
    var showWalkTime: Boolean
        get() = walkTimeState
        set(v) { walkTimeState = v; prefs.edit().putBoolean("showWalkTime", v).apply() }
    var notifyBefore: Boolean
        get() = beforeState
        set(v) { beforeState = v; prefs.edit().putBoolean("nBefore", v).apply() }
    var leadMinutes: Int
        get() = leadState
        set(v) { leadState = v; prefs.edit().putInt("nLead", v).apply() }
    var notifyTransfer: Boolean
        get() = transferState
        set(v) { transferState = v; prefs.edit().putBoolean("nTransfer", v).apply() }
    var notifyArrival: Boolean
        get() = arrivalState
        set(v) { arrivalState = v; prefs.edit().putBoolean("nArrival", v).apply() }
    var notifyLastService: Boolean
        get() = lastState
        set(v) { lastState = v; prefs.edit().putBoolean("nLast", v).apply() }
    var notifyUpdates: Boolean
        get() = updatesState
        set(v) { updatesState = v; prefs.edit().putBoolean("nUpdates", v).apply() }
}
