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
