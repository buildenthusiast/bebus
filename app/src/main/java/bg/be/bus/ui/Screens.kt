package bg.be.bus.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.be.bus.BuildConfig
import bg.be.bus.core.Departure
import bg.be.bus.core.Journey
import bg.be.bus.core.Router
import bg.be.bus.core.Running
import bg.be.bus.core.Stop
import bg.be.bus.core.Timetable
import bg.be.bus.core.fmt
import bg.be.bus.core.fmtDuration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val BG = Locale.forLanguageTag("bg")
private val DATE_FMT = DateTimeFormatter.ofPattern("EEE, d MMMM", BG)

fun nowMinutes(): Int = LocalTime.now().let { it.hour * 60 + it.minute }

fun dateLabel(d: LocalDate): String = when (d) {
    LocalDate.now() -> "днес"
    LocalDate.now().plusDays(1) -> "утре"
    else -> d.format(DATE_FMT)
}

private fun ymd(s: String): String = if (s.length == 8) "${s.substring(6)}.${s.substring(4, 6)}.${s.substring(0, 4)}" else s

// ---------- общи части ----------

@Composable
fun TopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
        else Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

@Composable
fun BeCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val m = modifier.fillMaxWidth()
    val colors = CardDefaults.cardColors(containerColor = CardBg)
    if (onClick != null) Card(onClick = onClick, modifier = m, colors = colors) { Column(Modifier.padding(16.dp)) { content() } }
    else Card(modifier = m, colors = colors) { Column(Modifier.padding(16.dp)) { content() } }
}

@Composable
fun Badge(text: String, color: Color = Accent) {
    Box(Modifier.background(color.copy(alpha = 0.16f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text.uppercase(BG), color = Muted, fontSize = 12.sp, letterSpacing = 1.sp, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
}

fun tripLabel(tt: Timetable, run: Running): String {
    val r = tt.routes[run.trip.route]
    val kind = if (r.isBus) "Автобус" else "Влак"
    return "$kind ${run.trip.number}"
}

// ---------- без данни ----------

@Composable
fun NoData(state: AppState, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        BrandHeader()
        Text("Няма заредено разписание", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("Свържи се с интернет, за да се свали разписанието веднъж. След това приложението работи и без връзка.", color = Muted)
        Spacer(Modifier.height(16.dp))
        if (state.updating) CircularProgressIndicator() else Button(onClick = onRetry) { Text("Свали разписанието") }
        state.message?.let { Spacer(Modifier.height(12.dp)); Text(it, color = Warn) }
    }
}

// ---------- начален екран ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(state: AppState, tt: Timetable) {
    var picking by remember { mutableStateOf<String?>(null) } // "from", "to", "board"
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var trainNo by remember { mutableStateOf("") }
    var trainError by remember { mutableStateOf<String?>(null) }

    picking?.let { what ->
        StationPicker(tt, state, title = when (what) { "from" -> "Откъде"; "to" -> "Докъде"; else -> "Табло на гара" },
            onClose = { picking = null }) { stop ->
            state.prefs.addStop(stop.name)
            when (what) {
                "from" -> state.from = stop
                "to" -> state.to = stop
                else -> state.go(Screen.Board(stop, LocalDate.now(), nowMinutes()))
            }
            picking = null
        }
        return
    }

    fun search() {
        val f = state.from ?: return
        val t = state.to ?: return
        state.prefs.addTrip(f.name, t.name)
        val time = state.time ?: if (state.date == LocalDate.now()) nowMinutes() else 0
        state.go(Screen.Results(f, t, state.date, time))
    }

    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandHeader(Modifier.weight(1f))
                IconButton(onClick = { state.go(Screen.About) }) { Icon(Icons.Filled.Info, "За приложението", tint = Muted) }
            }
            if (!tt.covers(state.date)) {
                Text("Разписанието е до ${ymd(tt.validTo)}. За избраната дата може да няма данни.", color = Warn, fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 8.dp))
            }
            BeCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        StationField("Откъде", state.from?.name) { picking = "from" }
                        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Line)
                        StationField("Докъде", state.to?.name) { picking = "to" }
                    }
                    TextButton(onClick = { val f = state.from; state.from = state.to; state.to = f }) {
                        Text("⇅", fontSize = 26.sp, color = Accent)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val today = LocalDate.now()
                    FilterChip(selected = state.date == today, onClick = { state.date = today }, label = { Text("Днес") })
                    FilterChip(selected = state.date == today.plusDays(1), onClick = { state.date = today.plusDays(1) }, label = { Text("Утре") })
                    FilterChip(selected = state.date > today.plusDays(1) || state.date < today, onClick = { showDate = true },
                        label = { Text(if (state.date > today.plusDays(1) || state.date < today) state.date.format(DateTimeFormatter.ofPattern("d.MM")) else "Дата") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = state.time == null, onClick = { state.time = null }, label = { Text("Сега") })
                    FilterChip(selected = state.time != null, onClick = { showTime = true },
                        label = { Text(state.time?.let { "от ${fmt(it)}" } ?: "Час") })
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = { search() }, enabled = state.from != null && state.to != null && state.from != state.to,
                    modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Търси връзки", fontSize = 16.sp) }
            }
        }

        val recent = state.prefs.recentTrips().mapNotNull { (a, b) ->
            val sa = tt.stops.firstOrNull { it.name == a }
            val sb = tt.stops.firstOrNull { it.name == b }
            if (sa != null && sb != null) sa to sb else null
        }
        if (recent.isNotEmpty()) {
            item { SectionTitle("Последни") }
            items(recent) { (a, b) ->
                Row(Modifier.fillMaxWidth().clickable { state.from = a; state.to = b }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${a.name}  →  ${b.name}", modifier = Modifier.weight(1f))
                    Text("избери", color = Accent, fontSize = 13.sp)
                }
            }
        }

        item {
            SectionTitle("Още")
            BeCard(onClick = { state.go(Screen.Map) }) {
                Text("Карта на живо", fontWeight = FontWeight.SemiBold)
                Text("Всички влакове и автобуси в движение сега", color = Muted, fontSize = 13.sp)
            }
            Spacer(Modifier.height(10.dp))
            BeCard(onClick = { picking = "board" }) {
                Text("Табло на гара", fontWeight = FontWeight.SemiBold)
                Text("Кои влакове заминават от гарата", color = Muted, fontSize = 13.sp)
            }
            Spacer(Modifier.height(10.dp))
            BeCard {
                Text("Влак по номер", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    fun find() {
                        val trips = tt.findTrips(trainNo)
                        val runs = tt.runningOn(state.date).filter { r -> trips.any { it.id == r.trip.id } }
                        val run = runs.firstOrNull() ?: trips.firstOrNull()?.let { Running(it, 0) }
                        if (run == null) trainError = "Няма влак с номер $trainNo в разписанието."
                        else { trainError = null; state.go(Screen.TripView(run, state.date)) }
                    }
                    OutlinedTextField(trainNo, { trainNo = it.filter { c -> c.isLetterOrDigit() }.take(8); trainError = null },
                        placeholder = { Text("напр. 8611") }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { find() }))
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { find() }, enabled = trainNo.isNotBlank()) { Text("Покажи") }
                }
                trainError?.let { Text(it, color = Warn, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
            }
            Spacer(Modifier.height(16.dp))
            val ops = tt.sources.map { it.agency.ifBlank { it.feed } }.distinct()
            val opsText = ops.take(2).joinToString() + if (ops.size > 2) " и още ${ops.size - 2} превозвача" else ""
            Text("Разписание: $opsText, до ${ymd(tt.validTo)}. Неофициално приложение.",
                color = Muted, fontSize = 12.sp)
            state.message?.let { Text(it, color = Accent, fontSize = 12.sp) }
        }
    }

    if (showDate) {
        val ds = rememberDatePickerState(initialSelectedDateMillis = state.date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    ds.selectedDateMillis?.let { state.date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    showDate = false
                }) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Отказ") } }) { DatePicker(ds) }
    }
    if (showTime) {
        val now = state.time ?: nowMinutes()
        val ts = rememberTimePickerState(initialHour = now / 60, initialMinute = now % 60, is24Hour = true)
        AlertDialog(onDismissRequest = { showTime = false },
            confirmButton = { TextButton(onClick = { state.time = ts.hour * 60 + ts.minute; showTime = false }) { Text("Готово") } },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Отказ") } },
            text = { TimePicker(ts) })
    }
}

@Composable
private fun StationField(label: String, value: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)) {
        Text(label, color = Muted, fontSize = 12.sp)
        Text(value ?: "Избери гара", fontSize = 18.sp, color = if (value == null) Muted else Text0, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun StationPicker(tt: Timetable, state: AppState, title: String, onClose: () -> Unit, onPick: (Stop) -> Unit) {
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val results = remember(q) {
        if (q.isBlank()) state.prefs.recentStops().mapNotNull { n -> tt.stops.firstOrNull { it.name == n } }
        else tt.searchStops(q)
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(title, onBack = onClose)
        OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Име на гара (кирилица или латиница)") },
            trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Filled.Close, "Изчисти") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { results.firstOrNull()?.let(onPick) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus))
        if (q.isBlank() && results.isNotEmpty()) Text("Последни", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 20.dp, top = 12.dp))
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            items(results, key = { it.id }) { s ->
                Text(s.name, fontSize = 17.sp, modifier = Modifier.fillMaxWidth().clickable { onPick(s) }.padding(vertical = 12.dp, horizontal = 4.dp))
                HorizontalDivider(color = Line)
            }
            if (q.isNotBlank() && results.isEmpty()) item { Text("Няма такава гара.", color = Muted, modifier = Modifier.padding(8.dp)) }
        }
    }
}

// ---------- резултати ----------

@Composable
fun ResultsScreen(state: AppState, router: Router, s: Screen.Results) {
    var extra by remember(s) { mutableIntStateOf(0) }
    val journeys = remember(s, extra, router) { router.search(s.from.id, s.to.id, s.date, s.time, max = 10 + extra) }
    Column(Modifier.fillMaxSize()) {
        TopBar("${s.from.name} → ${s.to.name}", "${dateLabel(s.date)}, от ${fmt(s.time)}", onBack = { state.back() })
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (journeys.isEmpty()) item {
                Text("Няма връзки след ${fmt(s.time)} за ${dateLabel(s.date)}.", modifier = Modifier.padding(top = 24.dp))
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { state.back(); state.go(s.copy(date = s.date.plusDays(1), time = 0)) }) { Text("Виж следващия ден") }
            }
            items(journeys) { j -> JourneyCard(j) { state.go(Screen.Details(j, s.date)) } }
            if (journeys.size >= 10 + extra) item {
                OutlinedButton(onClick = { extra += 10 }, modifier = Modifier.fillMaxWidth()) { Text("По-късни") }
            } else if (journeys.isNotEmpty()) item {
                TextButton(onClick = { state.back(); state.go(s.copy(date = s.date.plusDays(1), time = 0)) }) { Text("Следващия ден →") }
            }
        }
    }
}

@Composable
fun JourneyCard(j: Journey, onClick: () -> Unit) {
    BeCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${fmt(j.dep)} – ${fmt(j.arr)}", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (j.arr >= 1440 + (j.dep / 1440) * 1440) Badge("+1 ден", Warn)
        }
        Spacer(Modifier.height(4.dp))
        Text("${fmtDuration(j.duration)} · " + if (j.transfers == 0) "директен" else "${j.transfers} прекачв.",
            color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { j.legs.forEach { Badge(it.trip.number) } }
    }
}

@Composable
fun DetailsScreen(state: AppState, tt: Timetable, s: Screen.Details) {
    val j = s.journey
    Column(Modifier.fillMaxSize()) {
        TopBar("${tt.stops[j.legs.first().trip.stops[j.legs.first().from]].name} → ${tt.stops[j.legs.last().trip.stops[j.legs.last().to]].name}",
            "${dateLabel(s.date)} · ${fmtDuration(j.duration)}", onBack = { state.back() })
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            itemsIndexed(j.legs) { i, leg ->
                if (i > 0) {
                    val prev = j.legs[i - 1]
                    val wait = leg.dep - prev.arr
                    Text("Прекачване в ${tt.stops[leg.trip.stops[leg.from]].name} · $wait мин", color = Warn, fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp))
                }
                BeCard(onClick = { state.go(Screen.TripView(leg.run, s.date, leg.from, leg.to)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Badge(tripLabel(tt, leg.run))
                        Spacer(Modifier.width(8.dp))
                        Text("за ${leg.trip.headsign}", color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(10.dp))
                    StopRow(fmt(leg.dep), tt.stops[leg.trip.stops[leg.from]].name, bold = true)
                    val mid = leg.to - leg.from - 1
                    if (mid > 0) Text("   $mid междинни спирки · ${fmtDuration(leg.arr - leg.dep)}", color = Muted, fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 4.dp))
                    StopRow(fmt(leg.arr), tt.stops[leg.trip.stops[leg.to]].name, bold = true)
                    Text("Всички спирки →", color = Accent, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun StopRow(time: String, name: String, bold: Boolean = false, dim: Boolean = false, extra: String? = null) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(time, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, color = if (dim) Muted else Text0,
            modifier = Modifier.width(56.dp))
        Box(Modifier.size(8.dp).background(if (dim) Line else Accent, CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(name, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, color = if (dim) Muted else Text0, modifier = Modifier.weight(1f))
        if (extra != null) Text(extra, color = Muted, fontSize = 12.sp)
    }
}

@Composable
fun TripScreen(state: AppState, tt: Timetable, s: Screen.TripView) {
    val t = s.run.trip
    Column(Modifier.fillMaxSize()) {
        TopBar(tripLabel(tt, s.run), "${tt.stops[t.stops.first()].name} → ${t.headsign}", onBack = { state.back() })
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            items(t.stops.size) { i ->
                val inLeg = s.from < 0 || i in s.from..s.to
                val a = s.run.arr(i)
                val d = s.run.dep(i)
                val stopMin = d - a
                StopRow(fmt(if (i == 0) d else a), tt.stops[t.stops[i]].name, bold = i == s.from || i == s.to, dim = !inLeg,
                    extra = if (i > 0 && i < t.stops.size - 1 && stopMin > 0) "престой $stopMin мин" else null)
            }
            item {
                Spacer(Modifier.height(16.dp))
                Text("Часовете са по разписание. Закъсненията не се показват.", color = Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun BoardScreen(state: AppState, tt: Timetable, router: Router, s: Screen.Board) {
    val list: List<Departure> = remember(s, router) { router.departures(s.stop.id, s.date, s.time) }
    Column(Modifier.fillMaxSize()) {
        TopBar(s.stop.name, "Заминаващи · ${dateLabel(s.date)} от ${fmt(s.time)}", onBack = { state.back() })
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            if (list.isEmpty()) item { Text("Няма заминаващи до края на деня.", color = Muted, modifier = Modifier.padding(top = 24.dp)) }
            items(list) { d ->
                Row(Modifier.fillMaxWidth().clickable { state.go(Screen.TripView(d.run, s.date, d.index, d.trip.stops.size - 1)) }
                    .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(fmt(d.time), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(64.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.trip.headsign, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(tripLabel(tt, d.run), color = Muted, fontSize = 13.sp)
                    }
                }
                HorizontalDivider(color = Line)
            }
            item {
                TextButton(onClick = { state.back(); state.go(s.copy(date = s.date.plusDays(1), time = 0)) }) { Text("Следващия ден →") }
            }
        }
    }
}

// ---------- за приложението ----------

@Composable
fun AboutScreen(state: AppState, tt: Timetable, onUpdate: () -> Unit) {
    val ctx = LocalContext.current
    fun open(url: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    Column(Modifier.fillMaxSize()) {
        TopBar("За BE Bus", "Версия ${BuildConfig.VERSION_NAME}", onBack = { state.back() })
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                BeCard {
                    Text("Разписание", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text("Валидно: ${ymd(tt.validFrom)} – ${ymd(tt.validTo)}", color = Muted)
                    Text("Обновено: ${tt.generated.take(10)}", color = Muted)
                    Text("${tt.stops.size} гари, ${tt.trips.size} курса", color = Muted)
                    Spacer(Modifier.height(10.dp))
                    if (state.updating) CircularProgressIndicator(Modifier.size(24.dp))
                    else OutlinedButton(onClick = onUpdate) { Text("Провери за ново разписание") }
                    state.message?.let { Text(it, color = Accent, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
                }
            }
            item {
                BeCard {
                    Text("Източници на данни", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    tt.sources.groupBy { it.agency.ifBlank { it.feed } }.forEach { (agency, list) ->
                        val lic = list.map { it.license }.filter { it.isNotBlank() }.distinct().joinToString()
                        Text("$agency: GTFS" + (if (list.size > 1) " (${list.size} набора)" else "") +
                            (if (lic.isNotBlank()) ", лиценз $lic" else ""), color = Muted, fontSize = 14.sp)
                    }
                    Text("Данните идват от Националната точка за достъп до транспортни данни (sipbg.gov.bg).", color = Muted, fontSize = 14.sp)
                    Text("Карта: © сътрудниците на OpenStreetMap (ODbL).", color = Muted, fontSize = 14.sp)
                }
            }
            item {
                BeCard {
                    Text("Важно", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text("BE Bus е неофициално приложение и не е свързано с БДЖ. Разписанията може да се променят; провери на bdz.bg преди пътуване.",
                        color = Muted, fontSize = 14.sp)
                    TextButton(onClick = { open("https://www.bdz.bg") }) { Text("bdz.bg") }
                }
            }
            item {
                BeCard {
                    Text("Поверителност", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text("Без реклами, без акаунт и без проследяване. Търсенията остават само на телефона. Приложението сваля разписанието от GitHub и плочките на картата от OpenStreetMap.",
                        color = Muted, fontSize = 14.sp)
                    TextButton(onClick = { open("https://buildenthusiast.github.io/bebus/") }) { Text("Политика за поверителност") }
                }
            }
        }
    }
}
