package com.covilhadesloca.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.covilhadesloca.data.Coordinates
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Localização atual via Fused Location Provider (Google Play Services), com fallback no LocationManager. */
object LocationService {

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Uma leitura "fresca" (até 8 s); se falhar, a última conhecida. null sem permissão ou sem sinal. */
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): Coordinates? {
        if (!hasPermission(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        val fresh = withTimeoutOrNull(8_000) {
            val cts = CancellationTokenSource()
            try {
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).awaitOrNull()
            } finally {
                cts.cancel()
            }
        }
        val loc = fresh ?: client.lastLocation.awaitOrNull()
        return loc?.let { Coordinates(it.latitude, it.longitude) } ?: lastKnownFromSystem(context)
    }

    /** Atualizações contínuas (a cada ~5 s) enquanto houver quem esteja a recolher o Flow. */
    @SuppressLint("MissingPermission")
    fun updates(context: Context): Flow<Coordinates> = callbackFlow {
        if (!hasPermission(context)) {
            close()
            return@callbackFlow
        }
        val client = LocationServices.getFusedLocationProviderClient(context)
        client.lastLocation.awaitOrNull()?.let { trySend(Coordinates(it.latitude, it.longitude)) }
            ?: lastKnownFromSystem(context)?.let { trySend(it) }

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { trySend(Coordinates(it.latitude, it.longitude)) }
            }
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000)
            .setMinUpdateIntervalMillis(2_000)
            .build()
        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
        }
        awaitClose { client.removeLocationUpdates(callback) }
    }

    @SuppressLint("MissingPermission")
    private fun lastKnownFromSystem(context: Context): Coordinates? {
        if (!hasPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }
            .maxByOrNull { it.time }
            ?.let { Coordinates(it.latitude, it.longitude) }
    }
}

private suspend fun <T> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { if (cont.isActive) cont.resume(it) }
    addOnFailureListener { if (cont.isActive) cont.resume(null) }
    addOnCanceledListener { if (cont.isActive) cont.resume(null) }
}

/** Estado da permissão de localização + função para a pedir (fina e aproximada). */
class LocationPermission(val granted: Boolean, val request: () -> Unit)

@Composable
fun rememberLocationPermission(onResult: (Boolean) -> Unit = {}): LocationPermission {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(LocationService.hasPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        granted = result.values.any { it }
        onResult(granted)
    }
    return LocationPermission(granted) {
        launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
}

/** Localização atual, atualizada enquanto o ecrã está visível. null sem permissão / ainda sem leitura. */
@Composable
fun rememberUserLocation(enabled: Boolean): Coordinates? {
    val context = LocalContext.current
    var location by remember { mutableStateOf<Coordinates?>(null) }
    LaunchedEffect(enabled) {
        if (enabled) LocationService.updates(context).collect { location = it }
    }
    return location
}
