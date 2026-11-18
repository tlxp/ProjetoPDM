package com.covilhadesloca.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.vector.ImageVector
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.PlaceCatalog

/** Ícone de um local, conforme o tipo (terminal, estação, universidade, hospital, compras...). */
fun placeIcon(place: Place): ImageVector {
    val n = place.name
    return when {
        n.contains("Terminal") -> Icons.Filled.DirectionsBus
        n.contains("Estação") -> Icons.Filled.Train
        n.startsWith("UBI") -> Icons.Filled.School
        n.contains("Hospital") -> Icons.Filled.LocalHospital
        n.contains("Shopping") -> Icons.Filled.ShoppingBag
        n.contains("Jardim") || n.contains("Estádio") || n.contains("Pousada") -> Icons.Filled.Park
        n.contains("Industrial") -> Icons.Filled.Work
        n.contains("Praça") || n.contains("Mercado") || n.contains("Biblioteca") -> Icons.Filled.LocationCity
        PlaceCatalog.cities.any { it.name == n } -> Icons.Filled.LocationCity
        else -> Icons.Filled.Place
    }
}
