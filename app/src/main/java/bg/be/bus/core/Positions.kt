package bg.be.bus.core

import java.time.LocalDate

/**
 * Превозно средство на картата. Позицията е изчислена по разписанието (права линия между
 * съседните спирки), не е GPS. [next] е следващата спирка (позиция в курса).
 */
class Vehicle(val run: Running, val lat: Double, val lon: Double, val next: Int, val atStop: Boolean) {
    val trip get() = run.trip
}

object Positions {
    /** Всички курсове в движение в даден ден и минута (минути от полунощ). */
    fun at(tt: Timetable, date: LocalDate, minute: Double): List<Vehicle> =
        at(tt, tt.runningOn(date), minute)

    fun at(tt: Timetable, runs: List<Running>, minute: Double): List<Vehicle> {
        val out = ArrayList<Vehicle>()
        for (r in runs) {
            val t = r.trip
            val n = t.stops.size
            if (minute < r.dep(0) || minute >= r.arr(n - 1)) continue
            for (i in 0 until n) {
                val s = tt.stops[t.stops[i]]
                if (minute >= r.arr(i) && minute < r.dep(i)) { // стои на гарата
                    if (s.lat != 0.0) out += Vehicle(r, s.lat, s.lon, i, true)
                    break
                }
                if (i < n - 1 && minute >= r.dep(i) && minute < r.arr(i + 1)) { // между две спирки
                    val e = tt.stops[t.stops[i + 1]]
                    if (s.lat == 0.0 || e.lat == 0.0) break
                    val span = (r.arr(i + 1) - r.dep(i)).toDouble()
                    val f = if (span <= 0) 0.0 else (minute - r.dep(i)) / span
                    out += Vehicle(r, s.lat + (e.lat - s.lat) * f, s.lon + (e.lon - s.lon) * f, i + 1, false)
                    break
                }
            }
        }
        return out
    }
}
