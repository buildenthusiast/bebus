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

    /** Най-ранно пристигане в [to] при тръгване от [from] не по-рано от [start] (минути). */
    fun earliest(from: Int, to: Int, date: LocalDate, start: Int): Journey? {
        if (from == to) return null
        val d = day(date)
        val inf = Int.MAX_VALUE
        val arrival = IntArray(tt.stops.size) { inf }
        val inConn = arrayOfNulls<Conn>(tt.stops.size)
        val boarded = arrayOfNulls<Conn>(d.runs.size)
        arrival[from] = start

        var lo = 0
        var hi = d.conns.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (d.conns[mid].dep < start) lo = mid + 1 else hi = mid
        }
        for (k in lo until d.conns.size) {
            val c = d.conns[k]
            if (arrival[to] != inf && c.dep >= arrival[to]) break
            val onBoard = boarded[c.run] != null
            if (!onBoard) {
                val a = arrival[c.fromStop]
                if (a == inf) continue
                val ready = if (c.fromStop == from) start else a + minChange
                if (ready > c.dep) continue
                boarded[c.run] = c
            }
            if (c.toStop != from && c.arr < arrival[c.toStop]) {
                arrival[c.toStop] = c.arr
                inConn[c.toStop] = c
            }
        }
        if (arrival[to] == inf) return null

        val legs = ArrayList<Leg>()
        var s = to
        var guard = 0
        while (s != from && guard++ < 30) {
            val c = inConn[s] ?: return null
            val b = boarded[c.run] ?: return null
            legs += Leg(d.runs[c.run], b.fromIdx, c.fromIdx + 1)
            s = b.fromStop
        }
        if (s != from) return null
        legs.reverse()
        return Journey(legs)
    }

    /**
     * Няколко връзки за деня от [start] нататък. За всяко време на пристигане се взима
     * възможно най-късното тръгване (без излишно чакане на гарата).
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
        return out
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
