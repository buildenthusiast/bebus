package bg.be.bus.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import bg.be.bus.core.Journey
import bg.be.bus.core.Router
import bg.be.bus.core.Running
import bg.be.bus.core.Stop
import bg.be.bus.core.Place
import bg.be.bus.core.mergeTimetables
import bg.be.bus.core.Timetable
import bg.be.bus.data.Prefs
import bg.be.bus.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

sealed interface Screen {
    data object Search : Screen
    data class Results(val from: Place, val to: Place, val date: LocalDate, val time: Int) : Screen
    data class Details(val journey: Journey, val date: LocalDate) : Screen
    data class Board(val stop: Stop, val date: LocalDate, val time: Int) : Screen
    data class TripView(val run: Running, val date: LocalDate, val from: Int = -1, val to: Int = -1, val tt: Timetable? = null) : Screen
    data object About : Screen
    data object Map : Screen
}

/** Общо състояние на приложението: разписание, търсачка и избраните стойности на началния екран. */
class AppState(val prefs: Prefs) {
    var tt by mutableStateOf<Timetable?>(null)
    var router by mutableStateOf<Router?>(null)
    var loading by mutableStateOf(true)
    var updating by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    val stack = mutableStateListOf<Screen>(Screen.Search)

    var from by mutableStateOf<Place?>(null)
    var to by mutableStateOf<Place?>(null)
    var date by mutableStateOf<LocalDate>(LocalDate.now())
    /** null = „сега“. */
    var time by mutableStateOf<Int?>(null)

    /** Градски транспорт за картата (сваля се при поискване). */
    var cities by mutableStateOf<List<Timetable>>(emptyList())
    var citiesLoading by mutableStateOf(false)

    /** Основното разписание (влакове и междуградски автобуси); [tt] е мрежата заедно с градския транспорт. */
    var main by mutableStateOf<Timetable?>(null)

    fun set(t: Timetable?) {
        main = t
        rebuild()
    }

    fun rebuild() {
        val m = main
        val t = m?.let { mergeTimetables(it, cities) }
        tt = t
        router = t?.let { Router(it) }
        // Пазим избора по име, за да оцелее при ново разписание (адресите остават както са).
        fun keep(p: Place?): Place? = when {
            p == null -> null
            p.stop < 0 -> p
            else -> t?.stops?.firstOrNull { it.name == p.name }?.let { Place.of(it) }
        }
        from = keep(from)
        to = keep(to)
    }

    fun go(s: Screen) { stack.add(s) }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { BeTheme { App() } }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current.applicationContext
    val state = remember { AppState(Prefs(ctx)) }
    val scope = rememberCoroutineScope()

    fun refresh(force: Boolean) {
        if (state.updating) return
        state.updating = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Repo.update(ctx, state.tt, force) } }
            state.updating = false
            result.onSuccess { new ->
                if (new != null) {
                    state.set(new)
                    state.message = "Разписанието е обновено."
                } else if (force) state.message = "Разписанието е най-новото."
            }.onFailure { if (force) state.message = "Няма връзка за обновяване. Ползва се записаното разписание." }
        }
    }

    LaunchedEffect(Unit) {
        val t = withContext(Dispatchers.Default) { runCatching { Repo.load(ctx) }.getOrNull() }
        state.set(t)
        state.loading = false
        refresh(force = t == null)
        // Градският транспорт (метро, трамваи, тролейбуси, автобуси) за търсенето и картата.
        if (t != null && state.prefs.showCity() && !state.citiesLoading) {
            state.citiesLoading = true
            val cities = withContext(Dispatchers.IO) { runCatching { Repo.loadCities(ctx) }.getOrDefault(emptyList()) }
            state.citiesLoading = false
            if (cities.isNotEmpty()) {
                state.cities = cities
                withContext(Dispatchers.Default) { state.rebuild() }
            }
        }
    }

    // При връщане в приложението: пак проверка за ново разписание (най-много веднъж на 12 часа),
    // за да мине, ако при пускането е нямало интернет.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME && !state.loading) refresh(force = false)
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    BackHandler(enabled = state.stack.size > 1) { state.back() }

    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            val tt = state.tt
            val router = state.router
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                tt == null || router == null -> NoData(state) { refresh(true) }
                else -> when (val s = state.stack.last()) {
                    Screen.Search -> SearchScreen(state, tt)
                    is Screen.Results -> ResultsScreen(state, router, s)
                    is Screen.Details -> DetailsScreen(state, tt, s)
                    is Screen.Board -> BoardScreen(state, tt, router, s)
                    is Screen.TripView -> TripScreen(state, s.tt ?: tt, s)
                    Screen.About -> AboutScreen(state, state.main ?: tt) { refresh(true) }
                    Screen.Map -> MapScreen(state, state.main ?: tt)
                }
            }
        }
    }
}
