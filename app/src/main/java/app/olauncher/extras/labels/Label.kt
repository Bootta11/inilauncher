package app.olauncher.extras.labels

import org.json.JSONArray
import org.json.JSONObject

/** An app with a label: package and user (serial number). Every launcher activity of the app carries it. */
data class LabelApp(val packageName: String, val userSerial: Long) {
    val key: String get() = key(packageName, userSerial)

    companion object {
        fun key(packageName: String, userSerial: Long) = "$packageName|$userSerial"
    }
}

/**
 * A tag such as "AI" or "Games". An app can have several; the app list can show one label's apps.
 * [aliases]: other names a `#` search finds it by (e.g. "igre", "play" for Games).
 */
data class Label(val id: String, val name: String, val apps: List<LabelApp>, val aliases: List<String> = emptyList()) {
    val keys: Set<String> by lazy { apps.mapTo(HashSet()) { it.key } }

    /** The name and every alias. */
    val names: List<String> get() = listOf(name) + aliases

    companion object {
        const val MAX_ALIASES = 10
        const val MAX_NAME = 40

        /**
         * Cleans typed aliases ("igre, play ,, Games"): trimmed, no blanks, none equal to [name] or to
         * each other (any case), at most [MAX_ALIASES] of at most [MAX_NAME] characters.
         */
        fun cleanAliases(name: String, aliases: List<String>): List<String> {
            val seen = hashSetOf(name.trim().lowercase())
            return aliases.map { it.trim().take(MAX_NAME).trim() }
                .filter { it.isNotEmpty() && seen.add(it.lowercase()) }
                .take(MAX_ALIASES)
        }

        /** The label called [name] (any case), else one with it as an alias. A name wins over another label's alias. */
        fun find(labels: List<Label>, name: String): Label? {
            val wanted = name.trim()
            return labels.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
                ?: labels.firstOrNull { label -> label.aliases.any { it.equals(wanted, ignoreCase = true) } }
        }

        /** "igre, play" → ["igre", "play"] (also splits on ; and new lines). */
        fun splitAliases(text: String): List<String> = text.split(',', ';', '\n')
    }
}

/** JSON (de)serialisation of the label list. Pure, so it's unit tested. */
object LabelJson {

    fun encode(labels: List<Label>): String = JSONArray().apply {
        labels.forEach { label ->
            put(JSONObject().apply {
                put("id", label.id)
                put("name", label.name)
                if (label.aliases.isNotEmpty()) put("aliases", JSONArray(label.aliases))
                put("apps", JSONArray().apply {
                    label.apps.forEach { put(JSONObject().put("package", it.packageName).put("user", it.userSerial)) }
                })
            })
        }
    }.toString()

    /** Bad or missing data gives an empty list rather than a crash. */
    fun decode(json: String?): List<Label> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").ifBlank { return@mapNotNull null }
                val name = o.optString("name").trim().ifBlank { return@mapNotNull null }
                val apps = o.optJSONArray("apps") ?: JSONArray()
                val aliases = o.optJSONArray("aliases") ?: JSONArray()
                Label(id, name, (0 until apps.length()).mapNotNull { j ->
                    val a = apps.optJSONObject(j) ?: return@mapNotNull null
                    val pkg = a.optString("package").ifBlank { return@mapNotNull null }
                    LabelApp(pkg, a.optLong("user", 0))
                }.distinct(), Label.cleanAliases(name, (0 until aliases.length()).map { aliases.optString(it) }))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}

/** Which apps a label search or a chip shows. Pure, so it's unit tested. */
object LabelMatch {

    const val PREFIX = '#'

    fun isLabelQuery(query: CharSequence?): Boolean = query?.trimStart()?.startsWith(PREFIX) == true

    /** The labels a `#` search matches (all of them for a bare `#`); null when [query] isn't a label search. */
    fun matchingLabels(labels: List<Label>, query: CharSequence?): List<Label>? {
        val wanted = word(query)?.lowercase() ?: return null
        return labels.filter { label -> wanted.isEmpty() || label.names.any { nameMatches(it, wanted) } }
    }

    /**
     * The app keys for a `#` search: `#` alone gives every labelled app, `#ga` the apps of every
     * label whose name or alias (or a word in one) starts with "ga". Null when [query] isn't a label search.
     */
    fun keysFor(labels: List<Label>, query: CharSequence?): Set<String>? =
        matchingLabels(labels, query)?.flatMapTo(HashSet()) { it.keys }

    /**
     * The word to offer as another name ("Make #igre another name for…"): when a `#` search of at
     * least [MIN_OFFER] letters finds no label, and there are labels to add it to. Null otherwise.
     */
    fun aliasOffer(labels: List<Label>, query: CharSequence?): String? {
        val word = word(query)?.take(Label.MAX_NAME)?.trim() ?: return null
        if (word.length < MIN_OFFER || labels.isEmpty()) return null
        return word.takeIf { matchingLabels(labels, query).isNullOrEmpty() }
    }

    const val MIN_OFFER = 2

    /** The text after `#`, trimmed; null when [query] isn't a label search. */
    private fun word(query: CharSequence?): String? =
        if (!isLabelQuery(query)) null else query.toString().trim().drop(1).trim()

    private fun nameMatches(name: String, wanted: String): Boolean {
        val lower = name.lowercase()
        return lower.startsWith(wanted) || lower.split(' ', '-', '_', '&', '/').any { it.startsWith(wanted) }
    }
}
