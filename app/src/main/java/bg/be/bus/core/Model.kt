package bg.be.bus.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Гара или спирка. */
class Stop(val id: Int, val name: String, val lat: Double, val lon: Double) {
    /** Името на латиница и без главни букви, за търсене („sofia“ намира „София“). */
    val key: String = Translit.key(name)
}

class Route(val shortName: String, val longName: String, val type: Int, val agency: Int) {
    /** Вид превоз по GTFS: 2 влак, 3 автобус (и разширените 100–199 влакове, 700–799 автобуси). */
    val isBus: Boolean get() = type == 3 || type in 700..799
}

/** Календар на движение (GTFS calendar + calendar_dates). */
class Service(
    private val start: String,
    private val end: String,
    private val days: String,
    private val added: Set<String>,
    private val removed: Set<String>,
) {
    fun runsOn(date: LocalDate): Boolean {
        val d = date.format(YMD)
        if (d in removed) return false
        if (d in added) return true
        if (start.isEmpty() || d < start || d > end) return false
        return days.getOrNull(date.dayOfWeek.value - 1) == '1'
    }

    companion object {
        val YMD: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
    }
}

/** Курс (влак или автобус). Времената са минути от полунощ на деня, в който курсът тръгва. */
class Trip(
    val id: Int,
    val service: Int,
    val route: Int,
    val number: String,
    val headsign: String,
    val stops: IntArray,
    val arr: IntArray,
    val dep: IntArray,
) {
    fun indexOf(stop: Int, after: Int = -1): Int {
        for (i in after + 1 until stops.size) if (stops[i] == stop) return i
        return -1
    }
}

class Source(val feed: String, val url: String, val license: String, val agency: String)

class Timetable(
    val generated: String,
    val validFrom: String,
    val validTo: String,
    val sources: List<Source>,
    val agencies: List<String>,
    val stops: List<Stop>,
    val routes: List<Route>,
    val services: List<Service>,
    val trips: List<Trip>,
) {
    /** За всяка гара: курсовете, които минават през нея, и на коя позиция. */
    val tripsAt: Array<IntArray> by lazy {
        val lists = Array(stops.size) { ArrayList<Int>() }
        trips.forEach { t -> t.stops.forEach { s -> lists[s].add(t.id) } }
        Array(stops.size) { i -> lists[i].distinct().toIntArray() }
    }

    fun covers(date: LocalDate): Boolean {
        val d = date.format(Service.YMD)
        return validFrom.isEmpty() || (d >= validFrom && d <= validTo)
    }

    /**
     * Курсовете, които се движат в даден ден, с отместване на времето:
     * 0 за тръгналите този ден и -1440 за нощните, тръгнали предния ден и още в движение след полунощ.
     */
    fun runningOn(date: LocalDate): List<Running> {
        val today = BooleanArray(services.size) { services[it].runsOn(date) }
        val yesterday = BooleanArray(services.size) { services[it].runsOn(date.minusDays(1)) }
        val out = ArrayList<Running>()
        for (t in trips) {
            if (today[t.service]) out += Running(t, 0)
            if (yesterday[t.service] && t.arr.last() >= DAY) out += Running(t, -DAY)
        }
        return out
    }

    fun searchStops(query: String, limit: Int = 30): List<Stop> {
        val q = Translit.key(query)
        if (q.isEmpty()) return emptyList()
        val starts = ArrayList<Stop>()
        val words = ArrayList<Stop>()
        val contains = ArrayList<Stop>()
        for (s in stops) when {
            s.key.startsWith(q) -> starts += s
            s.key.split(' ', '-').any { it.startsWith(q) } -> words += s
            q in s.key -> contains += s
        }
        return (starts.sortedBy { it.name.length } + words.sortedBy { it.name } + contains.sortedBy { it.name }).take(limit)
    }

    fun findTrips(number: String): List<Trip> {
        val n = number.trim().replace(" ", "")
        if (n.isEmpty()) return emptyList()
        return trips.filter { it.number.replace(" ", "").equals(n, ignoreCase = true) }
            .distinctBy { it.stops.toList() to it.dep.first() }
    }

    companion object {
        const val DAY = 1440
    }
}

class Running(val trip: Trip, val offset: Int) {
    fun arr(i: Int) = trip.arr[i] + offset
    fun dep(i: Int) = trip.dep[i] + offset
}
