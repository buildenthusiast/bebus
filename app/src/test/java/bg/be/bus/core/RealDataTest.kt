package bg.be.bus.core

import bg.be.bus.data.PackParser
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Проба върху истинското разписание (assets/bebus-data.json.gz), ако е свалено при компилацията.
 * Печата няколко примерни търсения в лога на GitHub Actions.
 */
class RealDataTest {
    private val file = File("src/main/assets/bebus-data.json.gz")

    @Test fun mainRoutes() {
        assumeTrue("няма истински данни", file.exists())
        val tt = file.inputStream().use { PackParser.parseGzip(it) }
        val router = Router(tt)
        println("Разписание ${tt.validFrom}–${tt.validTo}: ${tt.stops.size} гари, ${tt.trips.size} курса, ${tt.routes.size} линии")
        println("Линии: " + tt.routes.joinToString { "${it.shortName}/${it.longName}/${it.type}" })
        println("Примерни гари: " + tt.stops.take(25).joinToString { it.name })
        var date = LocalDate.now()
        if (!tt.covers(date)) date = LocalDate.parse(tt.validFrom, Service.YMD)
        val pairs = listOf("sofia" to "varna", "sofia" to "burgas", "plovdiv" to "karlovo", "sofia" to "vidin", "ruse" to "sofia", "sofia" to "kulata")
        var found = 0
        for ((a, b) in pairs) {
            val from = tt.searchStops(a).firstOrNull()
            val to = tt.searchStops(b).firstOrNull()
            if (from == null || to == null) { println("$a → $b: няма гара ($from, $to)"); continue }
            val t0 = System.nanoTime()
            val js = router.search(from.id, to.id, date, 0)
            val ms = (System.nanoTime() - t0) / 1_000_000
            println("${from.name} → ${to.name} на $date: ${js.size} връзки за $ms ms")
            js.take(6).forEach { j ->
                println("   ${fmt(j.dep)}–${fmt(j.arr)} ${fmtDuration(j.duration)} " +
                    j.legs.joinToString(" | ") { "${it.trip.number} ${tt.stops[it.trip.stops[it.from]].name}→${tt.stops[it.trip.stops[it.to]].name}" })
            }
            if (js.isNotEmpty()) found++
        }
        val sofia = tt.searchStops("sofia").first()
        println("Табло ${sofia.name}: " + router.departures(sofia.id, date, 6 * 60, 8).joinToString { "${fmt(it.time)} ${it.trip.number} ${it.trip.headsign}" })
        assertTrue("нито една връзка по основните направления", found >= 3)
    }
}

/** Пакетът на София (най-големият градски), ако CI го е свалил в CITY_PACK. */
class CityPackTest {
    @Test fun sofiaParsesFastEnough() {
        val path = System.getenv("CITY_PACK")
        assumeTrue("няма CITY_PACK", path != null && File(path).exists())
        val rt = Runtime.getRuntime()
        rt.gc()
        val before = rt.totalMemory() - rt.freeMemory()
        val t0 = System.nanoTime()
        val tt = File(path!!).inputStream().use { PackParser.parseGzip(it) }
        val ms = (System.nanoTime() - t0) / 1_000_000
        rt.gc()
        val mb = (rt.totalMemory() - rt.freeMemory() - before) / 1024 / 1024
        val t1 = System.nanoTime()
        val vs = Positions.at(tt, LocalDate.now(), 8 * 60.0)
        val pms = (System.nanoTime() - t1) / 1_000_000
        println("София: ${tt.stops.size} спирки, ${tt.trips.size} курса, четене $ms ms, ~$mb MB; в 08:00 в движение ${vs.size} (за $pms ms)")
        assertTrue(vs.isNotEmpty())
    }

    @Test fun doorToDoorSofiaToPlovdiv() {
        val path = System.getenv("CITY_PACK")
        val main = File("src/main/assets/bebus-data.json.gz")
        assumeTrue("няма данни", path != null && File(path).exists() && main.exists())
        val tt = mergeTimetables(main.inputStream().use { PackParser.parseGzip(it) }, listOf(File(path!!).inputStream().use { PackParser.parseGzip(it) }))
        val r = Router(tt)
        var date = LocalDate.now()
        if (!tt.covers(date)) date = LocalDate.parse(tt.validFrom, Service.YMD)
        val ndk = Place("НДК", 42.6847, 23.3190)
        val plovdiv = Place("Пловдив, гара", 42.1365, 24.7420)
        val t0 = System.nanoTime()
        val js = r.search(ndk, plovdiv, date, 7 * 60, max = 4)
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("НДК → Пловдив на $date: ${js.size} варианта за $ms ms")
        js.forEach { j ->
            println("   ${fmt(j.dep)}–${fmt(j.arr)} " + j.parts.joinToString(" | ") { p ->
                when (p) {
                    is Walk -> "пеша ${p.minutes} мин до ${p.toName}"
                    is Leg -> "${tt.routes[p.trip.route].shortName.ifBlank { p.trip.number }} ${tt.stops[p.trip.stops[p.from]].name}→${tt.stops[p.trip.stops[p.to]].name}"
                    else -> ""
                }
            })
        }
        assertTrue(js.isNotEmpty())
    }
}
