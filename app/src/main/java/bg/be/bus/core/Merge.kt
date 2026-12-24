package bg.be.bus.core

/**
 * Слива основното разписание (влакове и междуградски автобуси) с градските в една мрежа за търсене.
 * Времената на курсовете се споделят, копират се само номерата на спирките.
 */
fun mergeTimetables(main: Timetable, extra: List<Timetable>): Timetable {
    if (extra.isEmpty()) return main
    val stops = ArrayList<Stop>(main.stops)
    val routes = ArrayList<Route>(main.routes)
    val services = ArrayList<Service>(main.services)
    val trips = ArrayList<Trip>(main.trips)
    val agencies = ArrayList<String>(main.agencies)
    val sources = ArrayList<Source>(main.sources)
    for (t in extra) {
        val so = stops.size
        val ro = routes.size
        val sv = services.size
        val ao = agencies.size
        t.stops.forEach { stops += Stop(so + it.id, it.name, it.lat, it.lon) }
        t.routes.forEach { routes += Route(it.shortName, it.longName, it.type, ao + it.agency) }
        services += t.services
        agencies += t.agencies
        sources += t.sources
        t.trips.forEach {
            trips += Trip(trips.size, sv + it.service, ro + it.route, it.number, it.headsign,
                IntArray(it.stops.size) { i -> so + it.stops[i] }, it.arr, it.dep)
        }
    }
    return Timetable(main.generated, main.validFrom, main.validTo, sources, agencies, stops, routes, services, trips)
}
