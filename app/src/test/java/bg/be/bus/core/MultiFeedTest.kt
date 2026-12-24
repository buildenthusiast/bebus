package bg.be.bus.core

import bg.be.bus.data.PackParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Влак + два автобусни фийда от НТД (tools/test_gtfs2pack.py). */
class MultiFeedTest {
    private val tt = javaClass.getResourceAsStream("/sample-multi-pack.json.gz")!!.use { PackParser.parseGzip(it) }
    private val router = Router(tt)
    private fun stop(name: String) = tt.stops.first { it.name == name }.id

    @Test fun busToBusTransfer() {
        val j = router.search(stop("Пловдив (автобус)"), stop("Калофер"), LocalDate.of(2026, 12, 14), 0).single()
        assertEquals(listOf("040203", "010003"), j.legs.map { tt.routes[it.trip.route].shortName })
        assertTrue(j.legs.all { tt.routes[it.trip.route].isBus })
        assertEquals("12:00", fmt(j.arr))
    }

    @Test fun sourcesKept() {
        assertEquals(3, tt.sources.size)
        assertEquals("Пловдив", tt.searchStops("plovdiv").first().name)
    }
}

class DoorToDoorTest {
    private val tt = javaClass.getResourceAsStream("/sample-multi-pack.json.gz")!!.use { PackParser.parseGzip(it) }
    private val monday = LocalDate.of(2026, 12, 14)

    @Test fun addressToAddressWithWalking() {
        // ~300 м от автобусната спирка в Пловдив до ~400 м от Калофер.
        val from = Place("ул. Тестова 1, Пловдив", 42.1425, 24.7510)
        val to = Place("Калофер, център", 42.6140, 24.9750)
        val j = Router(tt).search(from, to, monday, 9 * 60).first()
        assertEquals(listOf("040203", "010003"), j.legs.map { tt.routes[it.trip.route].shortName })
        assertTrue(j.parts.first() is Walk && j.parts.last() is Walk)
        val first = j.parts.first() as Walk
        assertEquals("Пловдив (автобус)", first.toName)
        assertEquals(10 * 60, first.arr)
        assertTrue(j.walkMinutes in 6..20)
    }

    @Test fun tooFarToWalk() {
        assertTrue(Router(tt).search(Place("далеч", 43.5, 26.0), Place("Калофер", 42.611, 24.975), monday, 0).isEmpty())
    }

    @Test fun mergedNetwork() {
        val bdz = javaClass.getResourceAsStream("/sample-pack.json.gz")!!.use { PackParser.parseGzip(it) }
        val m = mergeTimetables(bdz, listOf(tt))
        assertEquals(bdz.stops.size + tt.stops.size, m.stops.size)
        val r = Router(m)
        val kal = m.stops.first { it.name == "Калофер" }.id
        val pb = m.stops.first { it.name == "Пловдив (автобус)" }.id
        assertEquals("12:00", fmt(r.search(pb, kal, monday, 0).single().arr))
        // Влаковете от първото разписание още работят.
        assertEquals(3, r.search(m.stops.first { it.name == "София" }.id, m.stops.first { it.name == "Бургас" }.id, monday, 6 * 60).size)
    }
}
