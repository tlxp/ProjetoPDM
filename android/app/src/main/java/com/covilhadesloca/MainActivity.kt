package com.covilhadesloca

import android.content.res.Configuration
import android.os.Bundle
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
import com.covilhadesloca.data.Settings
import com.covilhadesloca.data.ThemeMode
import com.covilhadesloca.ui.ThemeState
import com.covilhadesloca.ui.screens.DeparturesScreen
import com.covilhadesloca.ui.screens.NotificationsScreen
import com.covilhadesloca.ui.screens.SettingsScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Help
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import com.covilhadesloca.ui.SplashScreen
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.data.TripMode
import com.covilhadesloca.ui.Accent
import com.covilhadesloca.ui.AppViewModel
import com.covilhadesloca.ui.CovilhaTheme
import com.covilhadesloca.ui.Field
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.ResultsState
import com.covilhadesloca.ui.Soft
import com.covilhadesloca.ui.screens.FullMapScreen
import com.covilhadesloca.ui.screens.HelpScreen
import com.covilhadesloca.ui.screens.HomeScreen
import com.covilhadesloca.ui.screens.LocationDeniedScreen
import com.covilhadesloca.ui.screens.MapPickerScreen
import com.covilhadesloca.ui.screens.PlanScreen
import com.covilhadesloca.ui.screens.ResultsScreen
import com.covilhadesloca.ui.screens.RouteDetailScreen
import com.covilhadesloca.ui.screens.StopsScreen

object Routes {
    const val HOME = "home"
    const val STOPS = "stops"
    const val HELP = "help"
    const val PLAN = "plan"
    const val MAP = "map/{field}"
    const val RESULTS = "results"
    const val DETAIL = "detail"
    const val FULL_MAP = "fullmap"
    const val LOCATION_DENIED = "location_denied"
    const val SETTINGS = "settings"
    const val NOTIFICATIONS = "notifications"
    const val DEPARTURES = "departures"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.covilhadesloca.data.BusNetwork.init(applicationContext)
        // Define o tema antes do primeiro desenho, para não haver um "flash" claro no modo escuro.
        ThemeState.dark = isDark(Settings(this).theme, systemIsDark(resources.configuration))
        setContent {
            val vm: AppViewModel = viewModel() // criado já no loading: aquece os dados das rotas
            val dark = isDark(vm.settings.theme, systemIsDark(LocalConfiguration.current))
            SideEffect {
                ThemeState.dark = dark
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            CovilhaTheme {
                Surface(Modifier.fillMaxSize(), color = Paper) {
                    var splash by remember { mutableStateOf(true) }
                    LaunchedEffect(Unit) {
                        delay(1900)
                        splash = false
                    }
                    Crossfade(splash, animationSpec = tween(400), label = "splash") { loading ->
                        if (loading) SplashScreen() else AppRoot(vm)
                    }
                }
            }
        }
    }
}

private fun systemIsDark(configuration: Configuration) =
    configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

private fun isDark(mode: ThemeMode, systemDark: Boolean) = when (mode) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> systemDark
}

@Composable
private fun AppRoot(vm: AppViewModel) {
    val nav = rememberNavController()
    val current by nav.currentBackStackEntryAsState()
    val route = current?.destination?.route
    val showBottomBar = route == Routes.HOME || route == Routes.STOPS || route == Routes.HELP

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.weight(1f)) {
            composable(Routes.HOME) {
                HomeScreen(
                    vm,
                    onSearch = { nav.navigate(Routes.PLAN) },
                    onOpenRecent = { nav.navigate(Routes.PLAN) },
                    onOpenGuide = { nav.navigateTab(Routes.HELP) },
                    onLocationDenied = { nav.navigate(Routes.LOCATION_DENIED) },
                    onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                    onOpenNotifications = { nav.navigate(Routes.NOTIFICATIONS) },
                    onOpenDepartures = { nav.navigate(Routes.DEPARTURES) },
                )
            }
            composable(Routes.STOPS) {
                StopsScreen(
                    onSelect = { place ->
                        vm.presetDestination(place)
                        nav.navigate(Routes.PLAN)
                    },
                    onPlanStop = { place, field ->
                        vm.changeTripMode(TripMode.WITHIN)
                        vm.setPlace(field, place)
                        nav.navigate(Routes.PLAN)
                    },
                )
            }
            composable(Routes.HELP) { HelpScreen() }
            composable(Routes.PLAN) {
                PlanScreen(
                    vm,
                    onBack = { nav.popBackStack() },
                    onPickOnMap = { field -> nav.navigate("map/${field.name}") },
                    onSearch = { vm.search(); nav.navigate(Routes.RESULTS) },
                )
            }
            composable(Routes.MAP) { entry ->
                val field = Field.valueOf(entry.arguments?.getString("field") ?: Field.DESTINATION.name)
                MapPickerScreen(
                    field = field,
                    initial = (if (field == Field.ORIGIN) vm.origin else vm.destination)?.coordinates,
                    tripMode = vm.tripMode,
                    onBack = { nav.popBackStack() },
                    onConfirm = { place -> vm.setPlace(field, place); nav.popBackStack() },
                )
            }
            composable(Routes.RESULTS) {
                ResultsScreen(
                    vm,
                    onBack = { nav.popBackStack(Routes.HOME, inclusive = false) },
                    onEdit = { nav.popBackStack(Routes.PLAN, inclusive = false) },
                    onOpenRoute = { vm.select(it); nav.navigate(Routes.DETAIL) },
                    onRetry = { vm.search() },
                )
            }
            composable(Routes.DETAIL) {
                val option = vm.selected
                if (option == null) {
                    LaunchedEffect(Unit) { nav.popBackStack() }
                } else {
                    RouteDetailScreen(
                        option,
                        watched = vm.tripKey(option) in vm.watchedKeys,
                        onToggleReminders = { vm.toggleTripReminders(option) },
                        onBack = { nav.popBackStack() },
                        onFullMap = { nav.navigate(Routes.FULL_MAP) },
                    )
                }
            }
            composable(Routes.FULL_MAP) {
                vm.selected?.let { FullMapScreen(it, onBack = { nav.popBackStack() }) }
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    vm,
                    onBack = { nav.popBackStack() },
                    onOpenNotifications = { nav.navigate(Routes.NOTIFICATIONS) },
                )
            }
            composable(Routes.NOTIFICATIONS) { NotificationsScreen(vm, onBack = { nav.popBackStack() }) }
            composable(Routes.DEPARTURES) { DeparturesScreen(vm.departuresBoard, onBack = { nav.popBackStack() }) }
            composable(Routes.LOCATION_DENIED) {
                LocationDeniedScreen(
                    onBack = { nav.popBackStack() },
                    onChooseManually = {
                        nav.popBackStack()
                        nav.navigate(Routes.PLAN)
                    },
                )
            }
        }
        if (showBottomBar) BottomBar(route) { nav.navigateTab(it) }
    }
}

private fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(current: String?, onSelect: (String) -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Soft)
            .padding(6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        BarItem("Início", Icons.Outlined.Home, current == Routes.HOME, Modifier.weight(1f)) { onSelect(Routes.HOME) }
        BarItem("Paragens", Icons.Outlined.LocationOn, current == Routes.STOPS, Modifier.weight(1f)) { onSelect(Routes.STOPS) }
        BarItem("Ajuda", Icons.Outlined.Help, current == Routes.HELP, Modifier.weight(1f)) { onSelect(Routes.HELP) }
    }
}

@Composable
private fun BarItem(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Paper else Soft)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = if (selected) Accent else Muted)
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Accent else Muted)
    }
}
