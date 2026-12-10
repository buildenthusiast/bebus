package bg.be.bus.core

/** Превръща текст на кирилица или латиница в общ ключ за търсене (латиница, малки букви). */
object Translit {
    private val map = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ж' to "zh", 'з' to "z",
        'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p",
        'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
        'ш' to "sh", 'щ' to "sht", 'ъ' to "a", 'ь' to "y", 'ю' to "yu", 'я' to "ya", 'ѝ' to "i", 'ё' to "yo",
        'ы' to "i", 'э' to "e",
    )

    fun key(text: String): String {
        val sb = StringBuilder(text.length + 4)
        for (c in text.lowercase()) {
            val m = map[c]
            when {
                m != null -> sb.append(m)
                c.isLetterOrDigit() -> sb.append(c)
                c == ' ' || c == '-' || c == '.' -> if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
            }
        }
        // Латинските варианти на едно и също: „sofiya“, „sofia“; „x“ като „h“; „w“ като „v“.
        return sb.toString().trim()
            .replace("iya", "ia").replace("ya", "ia").replace("yu", "iu")
            .replace('x', 'h').replace('w', 'v').replace('q', 'k')
    }
}
