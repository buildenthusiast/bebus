package bg.be.bus.core

import bg.be.bus.data.PackParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Проби върху измисления фийд от tools/test_gtfs2pack.py. */
class RouterTest {
    private val tt = javaClass.getResourceAsStream("/sample-pack.json.gz")!!.use { PackParser.parseGzip(it) }
    private val router = Router(tt)
    private fun stop(name: String) = tt.stops.first { it.name == name }.id
    private val monday = LocalDate.of(2026, 12, 14)

    @Test fun directTrains() {
        val js = router.search(stop("София"), stop("Бургас"), monday, 6 * 60)
        assertEquals(listOf("8611", "8621", "1621"), js.map { it.legs.single().trip.number })
        assertEquals("06:35", fmt(js[0].dep))
        assertEquals("04:50", fmt(js[2].arr))
        assertTrue(js[2].arr > 1440)
    }

    @Test fun oneTransfer() {
        val j = router.search(stop("София"), stop("Варна"), monday, 6 * 60).first()
        assertEquals(1, j.transfers)
        assertEquals(listOf("8611", "2612"), j.legs.map { it.trip.number })
        assertEquals("17:00", fmt(j.arr))
    }

    @Test fun calendarExceptions() {
        assertTrue(router.search(stop("Пловдив"), stop("Варна"), LocalDate.of(2026, 12, 25), 0).isEmpty())
        assertEquals(1, router.search(stop("Пловдив"), stop("Варна"), LocalDate.of(2026, 12, 26), 0).size)
        assertTrue(router.search(stop("Пловдив"), stop("Варна"), LocalDate.of(2026, 12, 27), 0).isEmpty())
    }

    @Test fun overnightFromPreviousDay() {
        val j = router.search(stop("Пловдив"), stop("Бургас"), monday.plusDays(1), 0).first()
        assertEquals("1621", j.legs.single().trip.number)
        assertEquals("00:55", fmt(j.dep))
    }

    @Test fun noConnectionBackwards() {
        assertNull(router.earliest(stop("Варна"), stop("София"), monday, 0))
    }

    @Test fun stationSearch() {
        assertEquals("София", tt.searchStops("sofia").first().name)
        assertEquals("София", tt.searchStops("Sofiya").first().name)
        assertEquals("Пловдив", tt.searchStops("plov").first().name)
        assertEquals("Горна Оряховица", tt.searchStops("ориах").first().name)
        assertEquals("Стара Загора", tt.searchStops("zag").first().name)
    }

    @Test fun departuresBoard() {
        val b = router.departures(stop("Пловдив"), monday, 9 * 60)
        assertEquals(listOf("8611", "2612", "8621", "1621"), b.map { it.trip.number })
    }

    @Test fun trainByNumber() {
        assertEquals(1, tt.findTrips("8611").size)
    }
}

class PositionsTest {
    private val tt = javaClass.getResourceAsStream("/sample-pack.json.gz")!!.use { PackParser.parseGzip(it) }
    private val monday = LocalDate.of(2026, 12, 14)

    @Test fun halfwayBetweenStations() {
        // 8611: София 06:35 → Пловдив 08:50; в 07:42:30 е по средата.
        val v = Positions.at(tt, monday, 7 * 60 + 42.5).single { it.trip.number == "8611" }
        val sof = tt.stops.first { it.name == "София" }
        val pld = tt.stops.first { it.name == "Пловдив" }
        assertEquals((sof.lat + pld.lat) / 2, v.lat, 1e-6)
        assertEquals(false, v.atStop)
        assertEquals(tt.stops[v.trip.stops[v.next]].name, "Пловдив")
    }

    @Test fun dwellingAndOvernight() {
        assertTrue(Positions.at(tt, monday, 8 * 60 + 55.0).single { it.trip.number == "8611" }.atStop)
        // Нощният 1621 (тръгнал в понеделник) е в движение във вторник в 01:00.
        assertTrue(Positions.at(tt, monday.plusDays(1), 60.0).any { it.trip.number == "1621" })
        assertTrue(Positions.at(tt, monday, 5 * 60.0).isEmpty())
    }
}
