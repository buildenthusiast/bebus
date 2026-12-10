package bg.be.bus.core

import java.time.LocalDate

/** Част от пътуване: в един влак/автобус от позиция [from] до позиция [to] по маршрута му. */
class Leg(val run: Running, val from: Int, val to: Int) {
    val trip get() = run.trip
    val dep get() = run.dep(from)
    val arr get() = run.arr(to)
}

class Journey(val legs: List<Leg>) {
    val dep get() = legs.first().dep
    val arr get() = legs.last().arr
    val duration get() = arr - dep
    val transfers get() = legs.size - 1
}

class Departure(val run: Running, val index: Int) {
    val time get() = run.dep(index)
    val trip get() = run.trip
}

/**
 * Търсене на връзки с Connection Scan Algorithm: всички отсечки „гара→следваща гара“ за деня,
 * сортирани по час на тръгване, се обхождат веднъж. Бързо е за мрежа с размера на БДЖ
 * (и за автобусите от НТД), напълно офлайн.
 */
class Router(private val tt: Timetable, private val minChange: Int = 5) {
    private class Conn(val run: Int, val fromStop: Int, val toStop: Int, val fromIdx: Int, val dep: Int, val arr: Int)

    private class Day(val runs: List<Running>, val conns: List<Conn>)

    private var cached: Pair<LocalDate, Day>? = null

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
        conns.sortWith(compareBy<Conn>({ it.dep }, { it.arr }))
        return Day(runs, conns).also { cached = date to it }
    }

    private class Hit(val conn: Conn, val board: Conn)

    /**
     * Най-ранно пристигане в [to] при тръгване от [from] не по-рано от [start] (минути).
     * Брои и влаковете (до [maxLegs]): при еднакво пристигане печели връзката с по-малко прекачвания.
     */
    fun earliest(from: Int, to: Int, date: LocalDate, start: Int, maxLegs: Int = 4): Journey? {
        if (from == to) return null
        val d = day(date)
        val inf = Int.MAX_VALUE
        val n = tt.stops.size
        // arrival[k][s]: най-ранно пристигане в s с най-много k влака.
        val arrival = Array(maxLegs + 1) { IntArray(n) { inf } }
        val hits = Array(maxLegs + 1) { arrayOfNulls<Hit>(n) }
        for (k in 0..maxLegs) arrival[k][from] = start
        val boardLegs = IntArray(d.runs.size) { inf }
        val boardConn = arrayOfNulls<Conn>(d.runs.size)

        var lo = 0
        var hi = d.conns.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (d.conns[mid].dep < start) lo = mid + 1 else hi = mid
        }
        for (i in lo until d.conns.size) {
            val c = d.conns[i]
            val best = arrival[maxLegs][to]
            if (best != inf && c.dep > best) break
            // Може ли да се качим тук с по-малко влака, отколкото досега?
            val cur = boardLegs[c.run]
            for (k in 1 until minOf(cur, maxLegs + 1)) {
                val a = arrival[k - 1][c.fromStop]
                if (a == inf) continue
                val ready = if (c.fromStop == from) start else a + minChange
                if (ready <= c.dep) {
                    boardLegs[c.run] = k
                    boardConn[c.run] = c
                    break
                }
            }
            val k0 = boardLegs[c.run]
            if (k0 == inf || c.toStop == from) continue
            val hit = Hit(c, boardConn[c.run]!!)
            for (k in k0..maxLegs) {
                if (c.arr < arrival[k][c.toStop]) {
                    arrival[k][c.toStop] = c.arr
                    hits[k][c.toStop] = hit
                } else break
            }
        }
        val best = arrival[maxLegs][to]
        if (best == inf) return null
        var k = (1..maxLegs).first { arrival[it][to] == best }

        val legs = ArrayList<Leg>()
        var s = to
        while (s != from && k > 0) {
            val h = hits[k][s] ?: return null
            legs += Leg(d.runs[h.conn.run], h.board.fromIdx, h.conn.fromIdx + 1)
            s = h.board.fromStop
            k--
        }
        if (s != from) return null
        legs.reverse()
        return Journey(legs)
    }

    /**
     * Няколко връзки за деня от [start] нататък. За всяко време на пристигане се взима
     * възможно най-късното тръгване (без излишно чакане на гарата). Явно безсмислени
     * обиколки (много по-дълги от най-бързата връзка) се махат.
     */
    fun search(from: Int, to: Int, date: LocalDate, start: Int, max: Int = 10): List<Journey> {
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
