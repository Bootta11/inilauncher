package app.olauncher.extras.labels

import android.content.Context
import app.olauncher.extras.ExtrasKeys
import app.olauncher.extras.ExtrasPrefs
import java.util.UUID

/** Labels saved in [ExtrasPrefs] as JSON. */
class LabelStore(context: Context) {

    private val prefs = ExtrasPrefs(context)

    /** Decoded once per change: the app list asks while it filters. */
    fun all(): List<Label> {
        val json = prefs.string(ExtrasKeys.LABELS)
        last?.let { (lastJson, labels) -> if (lastJson == json) return labels }
        return LabelJson.decode(json).also { last = json to it }
    }

    fun get(id: String): Label? = all().firstOrNull { it.id == id }

    /** A label with this name or alias (any case), if there is one. The name wins over another label's alias. */
    fun named(name: String): Label? = Label.find(all(), name)

    private fun save(labels: List<Label>) = prefs.setString(ExtrasKeys.LABELS, LabelJson.encode(labels))

    /** Makes a label, or gives the one that already has this name. */
    fun create(name: String): Label {
        named(name)?.let { return it }
        val label = Label(UUID.randomUUID().toString(), name.trim(), emptyList())
        save(all() + label)
        return label
    }

    /** A new name; an alias that now equals the name is dropped. */
    fun rename(id: String, name: String) = update(id) { it.copy(name = name.trim(), aliases = Label.cleanAliases(name, it.aliases)) }

    fun setAliases(id: String, aliases: List<String>) = update(id) { it.copy(aliases = Label.cleanAliases(it.name, aliases)) }

    /** Moves label [fromId]'s apps and aliases (and its name, as an alias) into [intoId], then deletes it. */
    fun merge(fromId: String, intoId: String) {
        val from = get(fromId) ?: return
        update(intoId) { into ->
            into.copy(apps = (into.apps + from.apps).distinct(), aliases = Label.cleanAliases(into.name, into.aliases + from.names))
        }
        delete(fromId)
    }

    fun delete(id: String) = save(all().filterNot { it.id == id })

    /** Moves the label to place [to] (the chip row's order). */
    fun move(id: String, to: Int) {
        val labels = all().toMutableList()
        val from = labels.indexOfFirst { it.id == id }
        if (from < 0 || to !in labels.indices) return
        labels.add(to, labels.removeAt(from))
        save(labels)
    }

    fun setApp(id: String, app: LabelApp, on: Boolean) = update(id) { label ->
        val has = app in label.apps
        when {
            on && !has -> label.copy(apps = label.apps + app)
            !on && has -> label.copy(apps = label.apps - app)
            else -> label
        }
    }

    /**
     * Adds [apps] to the label named [name] (made if missing). Nothing is ever taken away. [aliases]
     * are set only on a label made here; a label the user already has keeps its own other names.
     */
    fun addAll(name: String, apps: Collection<LabelApp>, aliases: List<String> = emptyList()) {
        val isNew = named(name) == null
        val id = create(name).id
        update(id) { label ->
            label.copy(apps = (label.apps + apps).distinct(), aliases = if (isNew) Label.cleanAliases(label.name, aliases) else label.aliases)
        }
    }

    fun labelsOf(app: LabelApp): List<Label> = all().filter { app in it.apps }

    private fun update(id: String, change: (Label) -> Label) =
        save(all().map { if (it.id == id) change(it) else it })

    private companion object {
        @Volatile var last: Pair<String?, List<Label>>? = null
    }
}
