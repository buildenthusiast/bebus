package bg.be.bus.core

import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sqrt

object Geo {
    /** Разстояние в метри (достатъчно точно за няколко километра). */
    fun meters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val x = (lon2 - lon1) * cos(Math.toRadians((lat1 + lat2) / 2)) * 111_320.0
        val y = (lat2 - lat1) * 110_540.0
        return sqrt(x * x + y * y)
    }

    /**
     * Минути пеша: права линия × 1,3 (улиците не са прави), 75 м/мин (4,5 км/ч),
     * плюс 1 минута за слизане/качване. Приблизително, не е по улиците.
     */
    fun walkMinutes(m: Double): Int = ceil(m * 1.3 / 75.0).toInt() + 1
}

/** Начало или край на търсене: спирка ([stop] ≥ 0) или точка (адрес, моето местоположение). */
data class Place(val name: String, val lat: Double, val lon: Double, val stop: Int = -1) {
    companion object {
        fun of(s: Stop) = Place(s.name, s.lat, s.lon, s.id)
    }
}

/** Бърз търсач на спирки около точка (решетка от клетки ~500 м). */
class StopIndex(private val stops: List<Stop>) {
    private val cell = 0.005
    private val grid = HashMap<Long, MutableList<Int>>()

    init {
        for (s in stops) if (s.lat != 0.0) grid.getOrPut(key(cellOf(s.lat), cellOf(s.lon))) { ArrayList(4) }.add(s.id)
    }

    private fun cellOf(v: Double) = Math.floor(v / cell).toInt()
    private fun key(a: Int, b: Int) = (a.toLong() shl 32) or (b.toLong() and 0xffffffffL)

    /** Спирките до [radius] метра от точката, най-близките първи: двойки (спирка, метри). */
    fun near(lat: Double, lon: Double, radius: Double, limit: Int = 60): List<Pair<Int, Double>> {
        val r = (radius / 400.0).toInt() + 1
        val ca = cellOf(lat)
        val cb = cellOf(lon)
        val out = ArrayList<Pair<Int, Double>>()
        for (a in ca - r..ca + r) for (b in cb - r..cb + r) {
            grid[key(a, b)]?.forEach { id ->
                val s = stops[id]
                val d = Geo.meters(lat, lon, s.lat, s.lon)
                if (d <= radius) out += id to d
            }
        }
        out.sortBy { it.second }
        return out.take(limit)
    }
}
