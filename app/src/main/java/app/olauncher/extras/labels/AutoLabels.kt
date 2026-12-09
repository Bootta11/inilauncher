package app.olauncher.extras.labels

import android.content.pm.ApplicationInfo

/**
 * Label suggestions from what apps say about themselves (Android's app category) plus a short
 * list of known AI apps (Android has no AI category). Pure, so it's unit tested; run on demand only.
 */
object AutoLabels {

    const val AI = "AI"

    /** Play Store ids, checked against their store pages. */
    val AI_PACKAGES = setOf(
        "com.openai.chatgpt",                               // ChatGPT
        "com.anthropic.claude",                             // Claude
        "com.google.android.apps.bard",                     // Gemini
        "ai.perplexity.app.android",                        // Perplexity
        "com.deepseek.chat",                                // DeepSeek
        "ai.x.grok",                                        // Grok
        "ai.mistral.chat",                                  // Le Chat
        "com.facebook.stella",                              // Meta AI
        "ai.character.app",                                 // Character AI
        "ai.inflection.pi",                                 // Pi
        "com.google.android.apps.labs.language.tailwind",   // NotebookLM
        "com.moonshot.kimichat",                            // Kimi
        "ai.qwenlm.chat.android",                           // Qwen
        "com.larus.nova",                                   // Doubao
    )

    /**
     * Other names a suggested label gets when Suggest labels creates it (never added to a label the
     * user already has), so "#songs" or "#chat" work from the start.
     */
    val ALIASES: Map<String, List<String>> = mapOf(
        AI to listOf("chat", "gpt", "assistant"),
        "Games" to listOf("play"),
        "Social" to listOf("friends"),
        "Music" to listOf("songs", "audio"),
        "Video" to listOf("movies", "tv"),
        "Photos" to listOf("pictures", "gallery"),
        "News" to listOf("headlines"),
        "Maps" to listOf("navigation", "travel"),
        "Productivity" to listOf("tools"),
    )

    /** The label for one of Android's app categories, or null for none / one we don't name. */
    fun nameFor(category: Int): String? = when (category) {
        ApplicationInfo.CATEGORY_GAME -> "Games"
        ApplicationInfo.CATEGORY_SOCIAL -> "Social"
        ApplicationInfo.CATEGORY_AUDIO -> "Music"
        ApplicationInfo.CATEGORY_VIDEO -> "Video"
        ApplicationInfo.CATEGORY_IMAGE -> "Photos"
        ApplicationInfo.CATEGORY_NEWS -> "News"
        ApplicationInfo.CATEGORY_MAPS -> "Maps"
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
        else -> null
    }

    /** One installed app: its key and Android category ([ApplicationInfo.CATEGORY_UNDEFINED] when it gives none). */
    data class Candidate(val app: LabelApp, val category: Int)

    /**
     * Label name → apps, AI first, then the others by size. A suggestion goes to the existing label
     * with that name or other name (and takes its name); apps it already has are left out, and a
     * label with nothing new isn't suggested.
     */
    fun suggest(candidates: List<Candidate>, existing: List<Label>): List<Pair<String, List<LabelApp>>> {
        val groups = LinkedHashMap<String, MutableList<LabelApp>>()
        candidates.forEach { c ->
            if (c.app.packageName in AI_PACKAGES) groups.getOrPut(AI) { mutableListOf() } += c.app
            nameFor(c.category)?.let { groups.getOrPut(it) { mutableListOf() } += c.app }
        }
        // Sorted by the suggested name (AI first), before it becomes the user's own label name
        return groups.entries.sortedWith(compareBy<Map.Entry<String, List<LabelApp>>> { if (it.key == AI) 0 else 1 })
            .mapNotNull { (name, apps) ->
                val label = Label.find(existing, name)
                val new = apps.distinct().filterNot { it.key in label?.keys.orEmpty() }
                if (new.isEmpty()) null else Triple(name == AI, label?.name ?: name, new)
            }
            .sortedWith(compareBy<Triple<Boolean, String, List<LabelApp>>> { if (it.first) 0 else 1 }.thenByDescending { it.third.size })
            .map { it.second to it.third }
    }
}
