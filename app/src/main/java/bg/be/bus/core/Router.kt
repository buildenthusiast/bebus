package bg.be.bus.core

import java.time.LocalDate

/** Част от пътуване: в един влак/автобус от позиция [from] до позиция [to] по маршрута му. */
class Leg(val run: Running, val from: Int, val to: Int) {
    val trip get() = run.trip
    val dep get() = run.dep(from)
    val arr get() = run.arr(to)
}

/** Ходене пеша (до спирка, между спирки или от спирка до адреса). */
class Walk(val fromName: String, val toName: String, val minutes: Int, val dep: Int) {
    val arr get() = dep + minutes
}

class Journey(val parts: List<Any>) {
    val legs: List<Leg> = parts.filterIsInstance<Leg>()
    val walks: List<Walk> = parts.filterIsInstance<Walk>()
    val dep: Int get() = when (val p = parts.first()) { is Leg -> p.dep; is Walk -> p.dep; else -> 0 }
    val arr: Int get() = when (val p = parts.last()) { is Leg -> p.arr; is Walk -> p.arr; else -> 0 }
    val duration get() = arr - dep
    val transfers get() = legs.size - 1
    val walkMinutes get() = walks.sumOf { it.minutes }
}

class Departure(val run: Running, val index: Int) {
    val time get() = run.dep(index)
    val trip get() = run.trip
}

/**
 * Търсене на връзки с Connection Scan Algorithm: всички отсечки „спирка→следваща спирка“ за деня,
 * сортирани по час на тръгване, се обхождат веднъж. Брои качванията (до [maxLegs]), така че при
 * еднакво пристигане печели връзката с по-малко прекачвания. Ходенето пеша е до/от началото и края
 * (до [accessMeters]) и между близки спирки (до [transferMeters]), например гара → автогара или
 * метро → трамвай. Всичко е офлайн, на телефона.
 */
class Router(
    private val tt: Timetable,
    private val minChange: Int = 5,
    private val maxLegs: Int = 5,
    private val accessMeters: Double = 1000.0,
    private val transferMeters: Double = 400.0,
) {
    private class Conn(val run: Int, val fromStop: Int, val toStop: Int, val fromIdx: Int, val dep: Int, val arr: Int)
    private class Day(val runs: List<Running>, val conns: Array<Conn>)

    private sealed interface Hit
    private class RideHit(val conn: Conn, val board: Conn) : Hit
    private class WalkHit(val fromStop: Int, val minutes: Int, val dep: Int) : Hit
    private class AccessHit(val minutes: Int) : Hit

    private var cached: Pair<LocalDate, Day>? = null
    val index by lazy { StopIndex(tt.stops) }

    /** Пешеходни връзки между близки спирки: за всяка спирка двойки (съседна спирка, минути). */
    private val footpaths: Array<IntArray> by lazy {
        Array(tt.stops.size) { i ->
            val s = tt.stops[i]
            if (s.lat == 0.0) IntArray(0) else {
                val list = index.near(s.lat, s.lon, transferMeters, 20).filter { it.first != i }
                IntArray(list.size * 2) { k -> if (k % 2 == 0) list[k / 2].first else Geo.walkMinutes(list[k / 2].second) }
            }
        }
    }

    private fun day(date: LocalDate): Day {
        cached?.let { if (it.first == date) return it.second }
        val runs = tt.runningOn(date)
        val conns = ArrayList<Conn>()
        runs.forEachIndexed { ri, r ->
            val t = r.trip
            for (i in 0 until t.stops.size - 1) {
                conns += Conn(ri, t.stops[i], t.stops[i + 1], i, r.dep(i), r.arr(i + 1))
            }
        }
        val arr = conns.toTypedArray()
        arr.sortWith(compareBy<Conn>({ it.dep }, { it.arr }))
        return Day(runs, arr).also { cached = date to it }
    }

    /** Спирките, от които може да се тръгне (или на които да се слезе), с минутите пеша. */
    private fun access(p: Place): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        if (p.stop >= 0) out[p.stop] = 0
        if (p.lat == 0.0) return out
        val radius = if (p.stop >= 0) transferMeters else accessMeters
        for ((s, m) in index.near(p.lat, p.lon, radius, 40)) out.putIfAbsent(s, Geo.walkMinutes(m))
        return out
    }

    fun earliest(from: Int, to: Int, date: LocalDate, start: Int): Journey? =
        earliest(Place.of(tt.stops[from]), Place.of(tt.stops[to]), date, start)

    /** Най-ранно пристигане в [to] при тръгване от [from] не по-рано от [start] (минути). */
    fun earliest(from: Place, to: Place, date: LocalDate, start: Int): Journey? {
        if (from.stop >= 0 && from.stop == to.stop) return null
        val d = day(date)
        val inf = Int.MAX_VALUE
        val n = tt.stops.size
        val arrival = Array(maxLegs + 1) { IntArray(n) { inf } }
        val hits = Array(maxLegs + 1) { arrayOfNulls<Hit>(n) }
        val acc = access(from)
        val egr = access(to)
        if (acc.isEmpty() || egr.isEmpty()) return null
        for ((s, w) in acc) {
            val h = AccessHit(w)
            for (k in 0..maxLegs) { arrival[k][s] = start + w; hits[k][s] = h }
        }
        val boardLegs = IntArray(d.runs.size) { inf }
        val boardConn = arrayOfNulls<Conn>(d.runs.size)
        var best = inf

        fun ready(k: Int, s: Int): Int {
            val a = arrival[k][s]
            if (a == inf) return inf
            return if (hits[k][s] is RideHit) a + minChange else a
        }

        fun reach(k0: Int, s: Int, time: Int, hit: Hit): Boolean {
            var improved = false
            for (k in k0..maxLegs) {
                if (time < arrival[k][s]) { arrival[k][s] = time; hits[k][s] = hit; improved = true } else break
            }
            if (improved) egr[s]?.let { w -> if (time + w < best) best = time + w }
            return improved
        }

        var lo = 0
        var hi = d.conns.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (d.conns[mid].dep < start) lo = mid + 1 else hi = mid
        }
        for (i in lo until d.conns.size) {
            val c = d.conns[i]
            if (c.dep >= best) break
            val cur = boardLegs[c.run]
            for (k in 1 until minOf(cur, maxLegs + 1)) {
                if (ready(k - 1, c.fromStop) <= c.dep) {
                    boardLegs[c.run] = k
                    boardConn[c.run] = c
                    break
                }
            }
            val k0 = boardLegs[c.run]
            if (k0 == inf) continue
            if (reach(k0, c.toStop, c.arr, RideHit(c, boardConn[c.run]!!))) {
                val fp = footpaths[c.toStop]
                var j = 0
                while (j < fp.size) {
                    reach(k0, fp[j], c.arr + fp[j + 1], WalkHit(c.toStop, fp[j + 1], c.arr))
                    j += 2
                }
            }
        }
        if (best == inf) return null

        // Най-малко качвания при най-ранното пристигане.
        var bk = -1
        var bs = -1
        loop@ for (k in 1..maxLegs) for ((s, w) in egr) {
            if (arrival[k][s] != inf && arrival[k][s] + w == best) { bk = k; bs = s; break@loop }
        }
        if (bk < 0) return null

        val parts = ArrayList<Any>()
        val endWalk = egr[bs]!!
        if (endWalk > 0 || to.stop < 0) parts += Walk(tt.stops[bs].name, to.name, endWalk, arrival[bk][bs])
        var s = bs
        var k = bk
        var guard = 0
        while (guard++ < 40) {
            when (val h = hits[k][s]) {
                is RideHit -> {
                    parts += Leg(d.runs[h.conn.run], h.board.fromIdx, h.conn.fromIdx + 1)
                    s = h.board.fromStop
                    k -= 1
                }
                is WalkHit -> {
                    parts += Walk(tt.stops[h.fromStop].name, tt.stops[s].name, h.minutes, h.dep)
                    s = h.fromStop
                }
                is AccessHit -> {
                    if (h.minutes > 0 || from.stop < 0) {
                        val firstDep = (parts.lastOrNull() as? Leg)?.dep ?: (start + h.minutes)
                        parts += Walk(from.name, tt.stops[s].name, h.minutes, firstDep - h.minutes)
                    }
                    parts.reverse()
                    return if (parts.any { it is Leg }) Journey(parts) else null
                }
                null -> return null
            }
        }
        return null
    }

    fun search(from: Int, to: Int, date: LocalDate, start: Int, max: Int = 10): List<Journey> =
        search(Place.of(tt.stops[from]), Place.of(tt.stops[to]), date, start, max)

    /**
     * Няколко връзки за деня от [start] нататък. За всяко време на пристигане се взима
     * възможно най-късното тръгване (без излишно чакане). Явно безсмислени обиколки се махат.
     */
    fun search(from: Place, to: Place, date: LocalDate, start: Int, max: Int = 10): List<Journey> {
        val out = ArrayList<Journey>()
        var t = start
        while (out.size < max) {
            var j = earliest(from, to, date, t) ?: break
            while (true) {
                val later = earliest(from, to, date, j.dep + 1) ?: break
                if (later.arr == j.arr) j = later else break
            }
            out += j
            t = j.dep + 1
        }
        val fastest = out.minOfOrNull { it.duration } ?: return out
        return out.filter { it.duration <= maxOf(fastest * 2, fastest + 90) }
    }

    /** Заминаващи от гара след [start] (табло). */
    fun departures(stop: Int, date: LocalDate, start: Int, max: Int = 60): List<Departure> {
        val d = day(date)
        val out = ArrayList<Departure>()
        for (r in d.runs) {
            val t = r.trip
            for (i in 0 until t.stops.size - 1) {
                if (t.stops[i] == stop && r.dep(i) >= start) out += Departure(r, i)
            }
        }
        out.sortBy { it.time }
        return out.take(max)
    }
}

fun fmt(min: Int): String {
    val m = ((min % 1440) + 1440) % 1440
    return "%02d:%02d".format(m / 60, m % 60)
}

fun fmtDuration(min: Int): String = if (min >= 60) "${min / 60} ч ${min % 60} мин" else "$min мин"
