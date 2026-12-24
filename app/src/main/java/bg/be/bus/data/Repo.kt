package bg.be.bus.data

import android.content.Context
import bg.be.bus.BuildConfig
import bg.be.bus.core.Timetable
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Разписанието идва от два места:
 *  1. вграденото в приложението (assets/bebus-data.json.gz, прави се при всяка компилация);
 *  2. по-ново, свалено от GitHub Releases (издание „data“, обновява се всяка седмица от GitHub Actions).
 * Ползва се по-новото от двете. Без интернет приложението работи с това, което има.
 */
object Repo {
    const val DATA_URL = "https://github.com/buildenthusiast/bebus/releases/download/data/bebus-data.json.gz"
    private const val FILE = "bebus-data.json.gz"
    private const val ASSET = "bebus-data.json.gz"
    private const val CHECK_EVERY_MS = 12 * 60 * 60 * 1000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("data", Context.MODE_PRIVATE)
    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    /** Зарежда разписанието (бавно, вика се извън главната нишка). null, ако няма никакви данни. */
    fun load(ctx: Context): Timetable? {
        val f = file(ctx)
        val downloaded = prefs(ctx).getString("generated", "") ?: ""
        if (f.exists() && downloaded > BuildConfig.DATA_GENERATED) {
            runCatching { f.inputStream().use { return PackParser.parseGzip(it) } }
            f.delete()
        }
        return runCatching { ctx.assets.open(ASSET).use { PackParser.parseGzip(it) } }.getOrNull()
    }

    /**
     * Проверява за ново разписание. Връща новото, ако има такова, иначе null.
     * [force] пропуска ограничението „най-много веднъж на 12 часа“.
     */
    fun update(ctx: Context, current: Timetable?, force: Boolean = false): Timetable? {
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        // След нова версия на приложението проверява веднага, иначе най-много веднъж на 12 часа.
        val installed = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        val newVersion = p.getLong("installed", -1) != installed
        if (newVersion) p.edit().putLong("installed", installed).putLong("checked", 0).apply()
        if (!force && !newVersion && now - p.getLong("checked", 0) < CHECK_EVERY_MS) return null
        val tmp = File(ctx.cacheDir, "$FILE.part")
        val c = URL(DATA_URL).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.instanceFollowRedirects = true
            p.getString("etag", null)?.let { c.setRequestProperty("If-None-Match", it) }
            val code = c.responseCode
            p.edit().putLong("checked", now).apply()
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) return null
            if (code != 200) throw java.io.IOException("HTTP $code")
            c.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            val tt = tmp.inputStream().use { PackParser.parseGzip(it) }
            p.edit().putString("etag", c.getHeaderField("ETag")).apply()
            val have = current?.generated ?: ""
            if (tt.generated <= have || tt.generated <= BuildConfig.DATA_GENERATED) return null
            if (!tmp.renameTo(file(ctx))) {
                tmp.copyTo(file(ctx), overwrite = true)
            }
            p.edit().putString("generated", tt.generated).apply()
            return tt
        } finally {
            c.disconnect()
            tmp.delete()
        }
    }

    /** Градовете с градски транспорт за картата (файлове bebus-city-<id>.json.gz в изданието „data“). */
    val CITIES = listOf(
        "sofia", "plovdiv", "varna", "burgas", "ruse", "stara-zagora", "pleven", "sliven", "dobrich", "shumen",
        "pernik", "haskovo", "yambol", "pazardzhik", "blagoevgrad", "veliko-tarnovo", "kazanlak", "silistra", "samokov", "aytos",
    )
    private const val CITY_URL = "https://github.com/buildenthusiast/bebus/releases/download/data/bebus-city-%s.json.gz"

    /**
     * Зарежда градския транспорт: сваля файла на всеки град най-много веднъж на ден,
     * а без интернет ползва записания. Град без файл се пропуска.
     */
    fun loadCities(ctx: Context): List<Timetable> {
        val dir = File(ctx.filesDir, "cities").apply { mkdirs() }
        val now = System.currentTimeMillis()
        return CITIES.mapNotNull { id ->
            val f = File(dir, "$id.json.gz")
            if (!f.exists() || now - f.lastModified() > 24 * 60 * 60 * 1000L) {
                runCatching {
                    val c = URL(CITY_URL.format(id)).openConnection() as HttpURLConnection
                    try {
                        c.connectTimeout = 15000
                        c.readTimeout = 60000
                        if (c.responseCode == 200) {
                            val tmp = File(dir, "$id.part")
                            c.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                            tmp.renameTo(f) || run { tmp.copyTo(f, true); tmp.delete() }
                        } else if (c.responseCode == 404) f.delete()
                    } finally { c.disconnect() }
                }
            }
            if (f.exists()) runCatching { f.inputStream().use { PackParser.parseGzip(it) } }.getOrNull() else null
        }
    }
}
