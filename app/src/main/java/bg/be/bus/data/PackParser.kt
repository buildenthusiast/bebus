package bg.be.bus.data

import bg.be.bus.core.Route
import bg.be.bus.core.Service
import bg.be.bus.core.Source
import bg.be.bus.core.Stop
import bg.be.bus.core.Timetable
import bg.be.bus.core.Trip
import java.io.InputStream
import java.io.Reader
import java.util.zip.GZIPInputStream

/**
 * Чете пакета, който прави tools/gtfs2pack.py (bebus-data.json.gz и bebus-city-*.json.gz).
 * Чете поточно, без да държи целия JSON в паметта: пакетът на София е ~15 MB JSON.
 */
object PackParser {
    const val VERSION = 1

    fun parseGzip(input: InputStream): Timetable =
        GZIPInputStream(input, 64 * 1024).reader(Charsets.UTF_8).buffered(64 * 1024).use { parse(it) }

    fun parse(json: String): Timetable = parse(json.reader())

    fun parse(reader: Reader): Timetable {
        val r = Json(reader)
        var version = 0
        var generated = ""
        var from = ""
        var to = ""
        var sources: List<Source> = emptyList()
        var agencies: List<String> = emptyList()
        val stops = ArrayList<Stop>()
        val routes = ArrayList<Route>()
        val services = ArrayList<Service>()
        val trips = ArrayList<Trip>()

        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "v" -> version = r.nextInt()
                "generated" -> generated = r.nextString()
                "from" -> from = r.nextString()
                "to" -> to = r.nextString()
                "agencies" -> agencies = r.stringList()
                "sources" -> {
                    val list = ArrayList<Source>()
                    r.beginArray()
                    while (r.hasNext()) {
                        val m = HashMap<String, String>()
                        r.beginObject()
                        while (r.hasNext()) { val k = r.nextName(); m[k] = r.nextString() }
                        r.endObject()
                        list += Source(m["feed"].orEmpty(), m["url"].orEmpty(), m["license"].orEmpty(), m["agency"].orEmpty())
                    }
                    r.endArray()
                    sources = list
                }
                "stops" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        r.beginArray()
                        val name = r.nextString()
                        val lat = r.nextDouble()
                        val lon = r.nextDouble()
                        r.skipRest()
                        stops += Stop(stops.size, name, lat, lon)
                    }
                    r.endArray()
                }
                "routes" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        r.beginArray()
                        val short = r.nextString()
                        val long = r.nextString()
                        val type = r.nextInt()
                        val agency = if (r.hasNext()) r.nextInt() else 0
                        r.skipRest()
                        routes += Route(short, long, type, agency)
                    }
                    r.endArray()
                }
                "services" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        r.beginArray()
                        val start = r.nextString()
                        val end = r.nextString()
                        val days = r.nextString()
                        val added = r.stringList().toHashSet()
                        val removed = r.stringList().toHashSet()
                        r.skipRest()
                        services += Service(start, end, days, added, removed)
                    }
                    r.endArray()
                }
                "trips" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        r.beginArray()
                        val svc = r.nextInt()
                        val route = r.nextInt()
                        val number = r.nextString()
                        val headsign = r.nextString()
                        val st = r.intArray()
                        val arr = r.intArray()
                        val dep = r.intArray()
                        r.skipRest()
                        trips += Trip(trips.size, svc, route, number, headsign, st, arr, dep)
                    }
                    r.endArray()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        require(version == VERSION) { "Непозната версия на данните: $version" }
        return Timetable(generated, from, to, sources, agencies, stops, routes, services, trips)
    }
}

/** Малък поточен JSON четец, достатъчен за пакетите (работи и на Android, и в JVM тестовете). */
private class Json(private val reader: Reader) {
    private var peeked = -2
    private val sb = StringBuilder()

    private fun read(): Int {
        if (peeked != -2) { val c = peeked; peeked = -2; return c }
        return reader.read()
    }

    private fun peekChar(): Int {
        if (peeked == -2) peeked = reader.read()
        return peeked
    }

    private fun skipWs(): Int {
        while (true) {
            val c = peekChar()
            if (c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code || c == ','.code || c == ':'.code) read() else return c
        }
    }

    private fun expect(ch: Char) {
        val c = skipWs()
        if (c != ch.code) throw IllegalStateException("Очаквах '$ch', а има '${if (c < 0) "край" else c.toChar().toString()}'")
        read()
    }

    fun beginObject() = expect('{')
    fun endObject() = expect('}')
    fun beginArray() = expect('[')
    fun endArray() = expect(']')

    fun hasNext(): Boolean {
        val c = skipWs()
        return c != ']'.code && c != '}'.code && c >= 0
    }

    fun nextName(): String = nextString()

    fun nextString(): String {
        val c = skipWs()
        if (c != '"'.code) {
            // Число или null на място на текст: връщаме го като текст.
            return literal()
        }
        read()
        sb.setLength(0)
        while (true) {
            val ch = read()
            when {
                ch < 0 -> throw IllegalStateException("Незатворен текст")
                ch == '"'.code -> return sb.toString()
                ch == '\\'.code -> {
                    when (val e = read()) {
                        'n'.code -> sb.append('\n'); 't'.code -> sb.append('\t'); 'r'.code -> sb.append('\r')
                        'b'.code -> sb.append('\b'); 'f'.code -> sb.append('\u000C')
                        'u'.code -> {
                            var v = 0
                            repeat(4) { v = v * 16 + Character.digit(read(), 16) }
                            sb.append(v.toChar())
                        }
                        else -> sb.append(e.toChar())
                    }
                }
                else -> sb.append(ch.toChar())
            }
        }
    }

    private fun literal(): String {
        sb.setLength(0)
        while (true) {
            val c = peekChar()
            if (c < 0 || c == ','.code || c == ']'.code || c == '}'.code || c == ' '.code || c == '\n'.code || c == ':'.code) break
            sb.append(read().toChar())
        }
        val s = sb.toString()
        return if (s == "null") "" else s
    }

    fun nextInt(): Int {
        skipWs()
        val s = literal()
        return s.toIntOrNull() ?: s.toDoubleOrNull()?.toInt() ?: 0
    }

    fun nextDouble(): Double {
        skipWs()
        return literal().toDoubleOrNull() ?: 0.0
    }

    fun stringList(): List<String> {
        if (skipWs() == 'n'.code) { literal(); return emptyList() }
        val out = ArrayList<String>()
        beginArray()
        while (hasNext()) out += nextString()
        endArray()
        return out
    }

    fun intArray(): IntArray {
        var buf = IntArray(32)
        var n = 0
        beginArray()
        while (hasNext()) {
            if (n == buf.size) buf = buf.copyOf(n * 2)
            buf[n++] = nextInt()
        }
        endArray()
        return buf.copyOf(n)
    }

    /** Прескача останалите елементи в текущия масив и го затваря. */
    fun skipRest() {
        while (hasNext()) skipValue()
        endArray()
    }

    fun skipValue() {
        when (skipWs()) {
            '{'.code -> { beginObject(); while (hasNext()) { nextName(); skipValue() }; endObject() }
            '['.code -> { beginArray(); while (hasNext()) skipValue(); endArray() }
            '"'.code -> nextString()
            else -> literal()
        }
    }
}
