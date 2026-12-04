package com.covilhadesloca.map

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import com.covilhadesloca.ui.Paper
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** Estilo do mapa (fundo branco, estradas pretas), em assets/map_style.json. */
internal object MapStyle {
    @Volatile private var cached: String? = null

    fun json(context: Context): String =
        cached ?: context.assets.open("map_style.json").bufferedReader().use { it.readText() }.also { cached = it }
}

/**
 * Mapa MapLibre para Compose. Trata do ciclo de vida do MapView e, quando o estilo acaba de
 * carregar, entrega um [MapHandle] para desenhar rota, locais e localização atual.
 *
 * @param interactive false = mapa fixo (sem arrastar/zoom), p. ex. o mini-mapa do detalhe da rota.
 * @param cornerRadius cantos arredondados. O mapa é uma TextureView, que ignora o clip do Compose e o
 *   outline da View, por isso os cantos são "pintados" por cima com [cornerColor] (a cor do fundo).
 */
@Composable
fun BaseMap(
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    cornerRadius: Dp = 0.dp,
    cornerColor: Color = Paper,
    onReady: (MapHandle) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOnReady by rememberUpdatedState(onReady)

    val mapView = remember {
        MapLibre.getInstance(context.applicationContext)
        // textureMode: o mapa comporta-se como uma View normal (animações de navegação, bottom sheet por cima).
        val options = MapLibreMapOptions.createFromAttributes(context)
            .textureMode(true)
            .logoEnabled(false)
            .compassEnabled(false)
            .rotateGesturesEnabled(false)
            .tiltGesturesEnabled(false)
            .scrollGesturesEnabled(interactive)
            .zoomGesturesEnabled(interactive)
            .doubleTapGesturesEnabled(interactive)
            .attributionEnabled(interactive)
        MapView(context, options).apply {
            onCreate(null)
            getMapAsync { map ->
                map.setStyle(Style.Builder().fromJson(MapStyle.json(context))) { style ->
                    currentOnReady(MapHandle(this, map, style))
                }
            }
        }
    }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            val state = lifecycle.currentState
            if (state.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (state.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    Box(modifier) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        if (cornerRadius > 0.dp) {
            Canvas(Modifier.fillMaxSize()) {
                val r = cornerRadius.toPx()
                val mask = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(r, r)))
                }
                drawPath(mask, cornerColor)
            }
        }
    }
}
