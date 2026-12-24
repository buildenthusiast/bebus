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
@Composable
fun MapScreen(state: AppState, tt: Timetable) {
    val ctx = LocalContext.current
    var selected by remember { mutableStateOf<Vehicle?>(null) }
    var showTrains by remember { mutableStateOf(true) }
    var showBuses by remember { mutableStateOf(true) }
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
        }
    }
    val trainIcon = remember { dot(ctx, Accent.toArgb(), false) }
    val busIcon = remember { dot(ctx, BusColor.toArgb(), false) }
    val selIcon = remember { dot(ctx, Brand.toArgb(), true) }
    val route = remember { Polyline(map).apply { outlinePaint.color = Brand.toArgb(); outlinePaint.strokeWidth = 6f } }
    val markers = remember { ArrayList<Marker>() }

    DisposableEffect(Unit) {
        map.onResume()
        onDispose { map.onPause(); map.onDetach() }
    }
    LaunchedEffect(Unit) {
        while (true) { delay(10_000); tick++ }
    }

    // Опресняване на маркерите.
    val selKey = selected?.let { it.trip.id * 2 + if (it.run.offset < 0) 1 else 0 }
    LaunchedEffect(tick, showTrains, showBuses, selKey) {
        val today = LocalDate.now()
        val vs = Positions.at(tt, today, nowMinute()).filter {
            val bus = tt.routes[it.trip.route].isBus
            (bus && showBuses) || (!bus && showTrains)
        }
        count = vs.size
        selected?.let { s -> selected = vs.firstOrNull { it.run.trip.id == s.run.trip.id && it.run.offset == s.run.offset } ?: s }
        map.overlays.removeAll(markers.toSet())
        markers.clear()
        val sel = selected
        for (v in vs) {
            val isSel = sel != null && v.run.trip.id == sel.run.trip.id && v.run.offset == sel.run.offset
            markers += Marker(map).apply {
                position = GeoPoint(v.lat, v.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = if (isSel) selIcon else if (tt.routes[v.trip.route].isBus) busIcon else trainIcon
                setInfoWindow(null)
                setOnMarkerClickListener { _, _ -> selected = v; true }
            }
        }
        map.overlays.remove(route)
        if (sel != null) {
            route.setPoints(sel.trip.stops.map { tt.stops[it] }.filter { it.lat != 0.0 }.map { GeoPoint(it.lat, it.lon) })
            map.overlays.add(route)
        }
        // Избраният най-отгоре.
        map.overlays.addAll(markers.sortedBy { it.icon === selIcon })
        map.invalidate()
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView({ map }, Modifier.fillMaxSize())
        Column(Modifier.fillMaxWidth()) {
            TopBar("Карта", "$count в движение · позиции по разписание", onBack = { state.back() })
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = showTrains, onClick = { showTrains = !showTrains }, label = { Text("Влакове") })
                FilterChip(selected = showBuses, onClick = { showBuses = !showBuses }, label = { Text("Автобуси") })
            }
        }
        selected?.let { v -> VehicleCard(state, tt, v, Modifier.align(Alignment.BottomCenter)) { selected = null } }
    }
}

@Composable
private fun VehicleCard(state: AppState, tt: Timetable, v: Vehicle, modifier: Modifier, onClose: () -> Unit) {
    val t = v.trip
    val r = v.run
    val first = tt.stops[t.stops.first()].name
    val last = tt.stops[t.stops.last()].name
    val next = tt.stops[t.stops[v.next]].name
    val route = tt.routes[t.route]
    val kind = when (route.shortName) {
        "БВ" -> "Бърз влак"; "ЕВ" -> "Експресен влак"; "ПВ" -> "Пътнически влак"; "КПВ" -> "Крайградски влак"
        "МБВ" -> "Международен влак"; else -> if (route.isBus) "Автобус" else "Влак"
    }
    val agency = tt.agencies.getOrNull(route.agency).orEmpty()
    BeCard(modifier.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Badge(t.number, if (route.isBus) Warn else Accent)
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
        OutlinedButton(onClick = { state.go(Screen.TripView(r, LocalDate.now(), v.next.coerceAtMost(t.stops.size - 1), t.stops.size - 1)) }) {
            Text("Всички спирки")
        }
    }
}
