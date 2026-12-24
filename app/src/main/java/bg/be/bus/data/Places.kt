package bg.be.bus.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import bg.be.bus.core.Place
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** Адреси и местоположение с вградените услуги на Android (без ключ и без такса). */
object Places {
    /** Търси адрес в България. Връща до 6 места. Бавно: вика се извън главната нишка. */
    @Suppress("DEPRECATION")
    fun geocode(ctx: Context, query: String): List<Place> {
        if (query.length < 3 || !Geocoder.isPresent()) return emptyList()
        return runCatching {
            Geocoder(ctx, Locale.forLanguageTag("bg")).getFromLocationName(query, 6, 41.2, 22.3, 44.3, 28.7).orEmpty()
        }.getOrDefault(emptyList()).map { a ->
            val name = (0..a.maxAddressLineIndex).joinToString(", ") { a.getAddressLine(it) }
                .removeSuffix(", България").removeSuffix(", Bulgaria")
            Place(name.ifBlank { query }, a.latitude, a.longitude)
        }.distinctBy { it.name }
    }

    fun hasPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Текущото местоположение (или последното известно до 10 мин), null ако няма разрешение или сигнал. */
    @SuppressLint("MissingPermission")
    suspend fun current(ctx: Context): Place? {
        if (!hasPermission(ctx)) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val recent = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .filter { System.currentTimeMillis() - it.time < 10 * 60_000 }
            .maxByOrNull { it.time }
        val loc: Location? = recent ?: if (Build.VERSION.SDK_INT >= 30) {
            withTimeoutOrNull(15_000) {
                suspendCancellableCoroutine { cont ->
                    val p = providers.firstOrNull { it != LocationManager.PASSIVE_PROVIDER } ?: LocationManager.NETWORK_PROVIDER
                    lm.getCurrentLocation(p, null, ctx.mainExecutor) { cont.resume(it) }
                }
            }
        } else null
        return loc?.let { Place("Моето местоположение", it.latitude, it.longitude) }
    }
}
