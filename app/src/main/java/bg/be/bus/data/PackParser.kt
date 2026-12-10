package bg.be.bus.data

import bg.be.bus.core.Route
import bg.be.bus.core.Service
import bg.be.bus.core.Source
import bg.be.bus.core.Stop
import bg.be.bus.core.Timetable
import bg.be.bus.core.Trip
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** Чете пакета, който прави tools/gtfs2pack.py (bebus-data.json.gz). */
object PackParser {
    const val VERSION = 1

    fun parseGzip(input: InputStream): Timetable =
        parse(GZIPInputStream(input).bufferedReader(Charsets.UTF_8).use { it.readText() })

    fun parse(json: String): Timetable {
        val o = JSONObject(json)
        require(o.optInt("v") == VERSION) { "Непозната версия на данните: ${o.optInt("v")}" }

        val sources = o.optJSONArray("sources").objects().map {
            Source(it.optString("feed"), it.optString("url"), it.optString("license"), it.optString("agency"))
        }
        val agencies = o.optJSONArray("agencies").strings()
        val stops = o.getJSONArray("stops").arrays().mapIndexed { i, a ->
            Stop(i, a.getString(0), a.optDouble(1, 0.0), a.optDouble(2, 0.0))
        }
        val routes = o.getJSONArray("routes").arrays().map { a ->
            Route(a.optString(0), a.optString(1), a.optInt(2, 2), a.optInt(3, 0))
        }
        val services = o.getJSONArray("services").arrays().map { a ->
            Service(a.optString(0), a.optString(1), a.optString(2, "0000000"),
                a.optJSONArray(3).strings().toHashSet(), a.optJSONArray(4).strings().toHashSet())
        }
        val trips = o.getJSONArray("trips").arrays().mapIndexed { i, a ->
            Trip(i, a.getInt(0), a.getInt(1), a.optString(2), a.optString(3),
                a.getJSONArray(4).ints(), a.getJSONArray(5).ints(), a.getJSONArray(6).ints())
        }
        return Timetable(o.optString("generated"), o.optString("from"), o.optString("to"),
            sources, agencies, stops, routes, services, trips)
    }

    private fun JSONArray?.arrays(): List<JSONArray> = if (this == null) emptyList() else List(length()) { getJSONArray(it) }
    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }
    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { getString(it) }
    private fun JSONArray.ints(): IntArray = IntArray(length()) { getInt(it) }
}
