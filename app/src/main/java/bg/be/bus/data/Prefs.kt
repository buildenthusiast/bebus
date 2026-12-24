package bg.be.bus.data

import android.content.Context

/** Последни търсения и гари. Пазят се по име на гарата, за да оцелеят при ново разписание. */
class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    fun recentTrips(): List<Pair<String, String>> =
        (p.getString("trips", "") ?: "").split('\n').filter { '\t' in it }.map { it.substringBefore('\t') to it.substringAfter('\t') }

    fun addTrip(from: String, to: String) {
        val list = listOf(from to to) + recentTrips().filter { it != (from to to) }
        p.edit().putString("trips", list.take(6).joinToString("\n") { "${it.first}\t${it.second}" }).apply()
    }

    fun recentStops(): List<String> = (p.getString("stops", "") ?: "").split('\n').filter { it.isNotBlank() }

    fun addStop(name: String) {
        val list = listOf(name) + recentStops().filter { it != name }
        p.edit().putString("stops", list.take(8).joinToString("\n")).apply()
    }

    fun showCity(): Boolean = p.getBoolean("showCity", true)
    fun setShowCity(v: Boolean) = p.edit().putBoolean("showCity", v).apply()
}
