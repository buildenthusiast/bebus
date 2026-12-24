package bg.be.bus.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import bg.be.bus.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import bg.be.bus.BuildConfig
import bg.be.bus.core.Positions
import bg.be.bus.core.Timetable
import bg.be.bus.core.Vehicle
import bg.be.bus.core.fmt
import kotlinx.coroutines.delay
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import bg.be.bus.core.Stop
import bg.be.bus.core.Place
import java.time.LocalDate
import java.time.LocalTime

private val BusColor = Warn

private fun dot(ctx: Context, color: Int, big: Boolean): BitmapDrawable {
    val d = ctx.resources.displayMetrics.density
    val r = (if (big) 9f else 6.5f) * d
    val size = (r * 2 + 4 * d).toInt()
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = 0xFF0E0F12.toInt()
    c.drawCircle(size / 2f, size / 2f, r + 1.5f * d, p)
    p.color = color
    c.drawCircle(size / 2f, size / 2f, r, p)
    return BitmapDrawable(ctx.resources, bmp)
}

/** Спирка: малко кръгче с празна среда (гарите са по-големи и в цвета на влаковете). */
private fun ring(ctx: Context, color: Int, big: Boolean): BitmapDrawable {
    val d = ctx.resources.displayMetrics.density
    val r = (if (big) 6f else 4.5f) * d
    val size = (r * 2 + 4 * d).toInt()
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = color
    c.drawCircle(size / 2f, size / 2f, r, p)
    p.color = 0xFF0E0F12.toInt()
    c.drawCircle(size / 2f, size / 2f, r - 2f * d, p)
    return BitmapDrawable(ctx.resources, bmp)
}

/** От това приближение нагоре картата показва и спирките. */
private const val STOPS_ZOOM = 14.5

/** Тъмна карта в BE стил: обърнати цветове, приглушени. */
private val darkTiles = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
    -0.8f, 0f, 0f, 0f, 220f,
    0f, -0.8f, 0f, 0f, 222f,
    0f, 0f, -0.8f, 0f, 228f,
    0f, 0f, 0f, 1f, 0f,
)).apply { postConcat(ColorMatrix().apply { setSaturation(0.3f) }) })

private fun nowMinute(): Double = LocalTime.now().let { it.hour * 60 + it.minute + it.second / 60.0 }

/**
 * Карта на всички влакове и автобуси в движение. Позициите са изчислени по разписанието
 * (между две спирки по права линия) и се опресняват на всеки 10 секунди.
 */
/** Превозно средство заедно с разписанието, от което е (основното или градско). */
private class MapVehicle(val tt: Timetable, val v: Vehicle, val city: Boolean) {
    val key get() = "${System.identityHashCode(tt)}:${v.trip.id}:${v.run.offset}"
    val isBus get() = city || tt.routes[v.trip.route].isBus
}

private val Traveled = Color(0xFFFF5A4E)
private val Ahead = Color(0xFF3DDC84)

/**
 * Карта на всички влакове и автобуси в движение. Позициите са изчислени по разписанието
 * (между две спирки по права линия) и се опресняват на всеки 10 секунди.
 */
@Composable
fun MapScreen(state: AppState, tt: Timetable) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<MapVehicle?>(null) }
    var selectedStop by remember { mutableStateOf<Stop?>(null) }
    var stopsShown by remember { mutableStateOf(false) }
    var showTrains by remember { mutableStateOf(true) }
    var showBuses by remember { mutableStateOf(true) }
    var showCity by remember { mutableStateOf(state.prefs.showCity()) }
    var count by remember { mutableStateOf(0) }
    var tick by remember { mutableStateOf(0) }

    val map = remember {
        Configuration.getInstance().apply {
            userAgentValue = "${BuildConfig.APPLICATION_ID}/${BuildConfig.VERSION_NAME}"
            osmdroidBasePath = File(ctx.cacheDir, "osmdroid")
            osmdroidTileCache = File(ctx.cacheDir, "osmdroid/tiles")
        }
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            overlayManager.tilesOverlay.setColorFilter(darkTiles)
            minZoomLevel = 6.0
            controller.setZoom(7.4)
            controller.setCenter(GeoPoint(42.75, 25.3))
            addMapListener(object : MapListener {
                override fun onScroll(event: ScrollEvent?): Boolean { tick++; return false }
                override fun onZoom(event: ZoomEvent?): Boolean { tick++; return false }
            })
        }
    }
    val trainIcon = remember { dot(ctx, Accent.toArgb(), false) }
    val busIcon = remember { dot(ctx, BusColor.toArgb(), false) }
    val selIcon = remember { dot(ctx, Brand.toArgb(), true) }
    val stopIcon = remember { ring(ctx, 0xFFB8BCC6.toInt(), false) }
    val stationIcon = remember { ring(ctx, Accent.toArgb(), true) }
    val stopMarkers = remember { ArrayList<Marker>() }
    // Цялата мрежа (влакове, междуградски и градски), за спирките и таблото им.
    val net = state.tt ?: tt
    // Гарите: спирки, през които минава поне един влак (не автобус, трамвай или метро).
    val stations = remember(net) {
        val r = net.routes
        val set = HashSet<Int>()
        for (t in net.trips) if (!r[t.route].isBus && (r[t.route].type == 2 || r[t.route].type in 100..117)) t.stops.forEach { set.add(it) }
        set
    }
    fun line(c: Color) = Polyline(map).apply { outlinePaint.color = c.toArgb(); outlinePaint.strokeWidth = 8f; outlinePaint.strokeCap = Paint.Cap.ROUND }
    val doneLine = remember { line(Traveled) }
    val aheadLine = remember { line(Ahead) }
    val markers = remember { ArrayList<Marker>() }

    DisposableEffect(Unit) {
        map.onResume()
        onDispose { map.onPause(); map.onDetach() }
    }
    LaunchedEffect(Unit) {
        while (true) { delay(10_000); tick++ }
    }
    // Градският транспорт се сваля отделно (по един файл на град), само ако е включен.
    LaunchedEffect(showCity) {
        state.prefs.setShowCity(showCity)
        if (showCity && state.cities.isEmpty() && !state.citiesLoading) {
            state.citiesLoading = true
            val loaded = withContext(Dispatchers.IO) { Repo.loadCities(ctx) }
            state.cities = loaded
            state.citiesLoading = false
            withContext(Dispatchers.Default) { state.rebuild() }
            tick++
        }
    }

    // Опресняване на маркерите (само видимите, за да не се бавят хилядите градски автобуси).
    val selKey = selected?.key
    LaunchedEffect(tick, showTrains, showBuses, showCity, selKey, state.cities) {
        delay(150) // при местене на картата се опреснява, след като пръстът спре
        val today = LocalDate.now()
        val minute = nowMinute()
        val box = map.boundingBox
        val all = withContext(Dispatchers.Default) {
            val main = Positions.at(tt, today, minute).map { MapVehicle(tt, it, false) }
            val city = if (showCity) state.cities.flatMap { c -> Positions.at(c, today, minute).map { MapVehicle(c, it, true) } } else emptyList()
            (main + city).filter { (it.isBus && showBuses) || (!it.isBus && showTrains) }
        }
        count = all.size
        val sel = selected?.let { s -> all.firstOrNull { it.key == s.key } ?: s }
        if (sel !== selected) selected = sel
        val visible = all.filter { box.contains(it.v.lat, it.v.lon) || it.key == sel?.key }.take(1500)
        map.overlays.removeAll(markers.toSet())
        markers.clear()
        for (mv in visible) {
            val isSel = mv.key == sel?.key
            markers += Marker(map).apply {
                position = GeoPoint(mv.v.lat, mv.v.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = if (isSel) selIcon else if (mv.isBus) busIcon else trainIcon
                setInfoWindow(null)
                setOnMarkerClickListener { _, _ -> selected = mv; true }
            }
        }
        map.overlays.remove(doneLine)
        map.overlays.remove(aheadLine)
        if (sel != null) {
            // Изминатото (червено): от началната спирка до превозното средство; оставащото (зелено): до последната.
            val pts = sel.v.trip.stops.map { sel.tt.stops[it] }
            val here = GeoPoint(sel.v.lat, sel.v.lon)
            val done = pts.subList(0, sel.v.next).filter { it.lat != 0.0 }.map { GeoPoint(it.lat, it.lon) } + here
            val ahead = listOf(here) + pts.subList(sel.v.next, pts.size).filter { it.lat != 0.0 }.map { GeoPoint(it.lat, it.lon) }
            doneLine.setPoints(done)
            aheadLine.setPoints(ahead)
            map.overlays.add(doneLine)
            map.overlays.add(aheadLine)
        }
        // Спирките и гарите: само при приближаване и само видимите, под превозните средства.
        map.overlays.removeAll(stopMarkers.toSet())
        stopMarkers.clear()
        val zoomedIn = map.zoomLevelDouble >= STOPS_ZOOM
        stopsShown = zoomedIn
        if (zoomedIn) {
            val inBox = withContext(Dispatchers.Default) {
                net.stops.filter { it.lat != 0.0 && box.contains(it.lat, it.lon) }.take(600)
            }
            for (st in inBox) {
                stopMarkers += Marker(map).apply {
                    position = GeoPoint(st.lat, st.lon)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = if (st.id in stations) stationIcon else stopIcon
                    setInfoWindow(null)
                    setOnMarkerClickListener { _, _ -> selected = null; selectedStop = st; true }
                }
            }
            map.overlays.addAll(stopMarkers.sortedBy { it.icon === stationIcon })
        }
        map.overlays.addAll(markers.sortedBy { it.icon === selIcon })
        map.invalidate()
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView({ map }, Modifier.fillMaxSize())
        // Тъмен преливащ фон зад заглавието, за да се чете върху картата.
        Column(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(Color(0xF20E0F12), Color(0xCC0E0F12), Color.Transparent))).padding(bottom = 12.dp)) {
            TopBar("Карта", "$count в движение · позиции по разписание", onBack = { state.back() })
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = showTrains, onClick = { showTrains = !showTrains }, label = { Text("Влакове") })
                FilterChip(selected = showBuses, onClick = { showBuses = !showBuses }, label = { Text("Автобуси") })
                FilterChip(selected = showCity, onClick = { showCity = !showCity },
                    label = { Text(if (state.citiesLoading) "Градски…" else "Градски") })
            }
        }
        if (!stopsShown && selected == null && selectedStop == null) {
            Text("Приближи, за да видиш спирките и гарите", color = Muted, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
                    .background(Color(0xE60E0F12), androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 8.dp))
        }
        selected?.let { mv -> VehicleCard(state, mv.tt, mv.v, mv.city, Modifier.align(Alignment.BottomCenter)) { selected = null } }
        selectedStop?.let { st -> StopCard(state, st, st.id in stations, Modifier.align(Alignment.BottomCenter)) { selectedStop = null } }
    }
}

@Composable
private fun StopCard(state: AppState, st: Stop, station: Boolean, modifier: Modifier, onClose: () -> Unit) {
    BeCard(modifier.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(st.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (station) "Гара" else "Спирка", color = Muted, fontSize = 13.sp)
            }
            androidx.compose.material3.TextButton(onClick = onClose) { Text("✕", color = Muted) }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { state.go(Screen.Board(st, LocalDate.now(), LocalTime.now().let { it.hour * 60 + it.minute })) }) {
                Text("Заминаващи")
            }
            OutlinedButton(onClick = { state.from = Place.of(st); state.back() }) { Text("Оттук") }
            OutlinedButton(onClick = { state.to = Place.of(st); state.back() }) { Text("Дотук") }
        }
    }
}

@Composable
private fun VehicleCard(state: AppState, tt: Timetable, v: Vehicle, city: Boolean, modifier: Modifier, onClose: () -> Unit) {
    val t = v.trip
    val r = v.run
    val first = tt.stops[t.stops.first()].name
    val last = tt.stops[t.stops.last()].name
    val next = tt.stops[t.stops[v.next]].name
    val route = tt.routes[t.route]
    val kind = when (route.shortName) {
        "БВ" -> "Бърз влак"; "ЕВ" -> "Експресен влак"; "ПВ" -> "Пътнически влак"; "КПВ" -> "Крайградски влак"
        "МБВ" -> "Международен влак"
        else -> when {
            city && route.type == 0 -> "Трамвай ${route.shortName}"
            city && route.type == 1 -> "Метро ${route.shortName}"
            city && route.type == 11 -> "Тролейбус ${route.shortName}"
            city || route.isBus -> "Автобус ${route.shortName}".trim()
            else -> "Влак"
        }
    }
    val agency = tt.agencies.getOrNull(route.agency).orEmpty()
    BeCard(modifier.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Badge(t.number, if (city || route.isBus) Warn else Accent)
            Spacer(Modifier.width(8.dp))
            Text(kind, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            androidx.compose.material3.TextButton(onClick = onClose) { Text("✕", color = Muted) }
        }
        Text("$first → $last", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("${fmt(r.dep(0))} – ${fmt(r.arr(t.stops.size - 1))}" + if (agency.isNotBlank()) " · $agency" else "", color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        Text(if (v.atStop) "Сега на спирка $next, тръгва в ${fmt(r.dep(v.next))}" else "Следваща спирка: $next в ${fmt(r.arr(v.next))}", fontSize = 14.sp)
        Text("Позицията е по разписание, без закъсненията.", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { state.go(Screen.TripView(r, LocalDate.now(), v.next.coerceAtMost(t.stops.size - 1), t.stops.size - 1, tt)) }) {
            Text("Всички спирки")
        }
    }
}
