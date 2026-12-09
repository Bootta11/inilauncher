package app.olauncher.extras

import android.content.pm.ApplicationInfo
import app.olauncher.extras.labels.AutoLabels
import app.olauncher.extras.labels.Label
import app.olauncher.extras.labels.LabelApp
import app.olauncher.extras.labels.LabelJson
import app.olauncher.extras.labels.LabelMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelsTest {

    private val chat = LabelApp("com.openai.chatgpt", 0)
    private val claude = LabelApp("com.anthropic.claude", 0)
    private val chess = LabelApp("com.example.chess", 0)
    private val workChat = LabelApp("com.openai.chatgpt", 10)

    private val labels = listOf(
        Label("a", "AI", listOf(chat, claude, workChat)),
        Label("g", "Board games", listOf(chess), aliases = listOf("igre", "Play time")),
        Label("e", "Empty", emptyList()),
    )

    @Test
    fun jsonRoundTrip() {
        assertEquals(labels, LabelJson.decode(LabelJson.encode(labels)))
    }

    @Test
    fun badJsonGivesEmptyList() {
        assertTrue(LabelJson.decode(null).isEmpty())
        assertTrue(LabelJson.decode("").isEmpty())
        assertTrue(LabelJson.decode("nope").isEmpty())
        assertTrue(LabelJson.decode("{}").isEmpty())
    }

    @Test
    fun jsonSkipsLabelsWithoutIdOrNameAndAppsWithoutPackage() {
        val json = """[{"name":"no id"},{"id":"x","name":"  "},{"id":"y","name":"Y","apps":[{"user":0},{"package":"p"},{"package":"p"}]}]"""
        assertEquals(listOf(Label("y", "Y", listOf(LabelApp("p", 0)))), LabelJson.decode(json))
    }

    @Test
    fun keysTellProfilesApart() {
        assertTrue("com.openai.chatgpt|0" in labels[0].keys)
        assertTrue("com.openai.chatgpt|10" in labels[0].keys)
        assertFalse("com.example.chess|0" in labels[0].keys)
    }

    @Test
    fun onlyHashQueriesAreLabelSearches() {
        assertTrue(LabelMatch.isLabelQuery("#ai"))
        assertTrue(LabelMatch.isLabelQuery(" #"))
        assertFalse(LabelMatch.isLabelQuery("ai"))
        assertFalse(LabelMatch.isLabelQuery("a#"))
        assertFalse(LabelMatch.isLabelQuery(null))
        assertNull(LabelMatch.keysFor(labels, "chat"))
    }

    @Test
    fun hashAloneListsEveryLabelledApp() {
        assertEquals(setOf(chat.key, claude.key, workChat.key, chess.key), LabelMatch.keysFor(labels, "#"))
    }

    @Test
    fun hashMatchesNameOrAWordInIt() {
        assertEquals(setOf(chat.key, claude.key, workChat.key), LabelMatch.keysFor(labels, "#ai"))
        assertEquals(setOf(chat.key, claude.key, workChat.key), LabelMatch.keysFor(labels, "#A"))
        assertEquals(setOf(chess.key), LabelMatch.keysFor(labels, "#gam"))
        assertEquals(setOf(chess.key), LabelMatch.keysFor(labels, "# board"))
        assertEquals(emptySet<String>(), LabelMatch.keysFor(labels, "#zzz"))
    }

    @Test
    fun hashMatchesAliasesToo() {
        assertEquals(setOf(chess.key), LabelMatch.keysFor(labels, "#igr"))
        assertEquals(setOf(chess.key), LabelMatch.keysFor(labels, "#time"))
        assertEquals(setOf(chess.key), LabelMatch.keysFor(labels, "#PLAY"))
    }

    @Test
    fun aliasesAreCleaned() {
        assertEquals(listOf("igre", "play"), Label.cleanAliases("Games", Label.splitAliases(" igre, play ,, games; IGRE ")))
        assertEquals(Label.MAX_ALIASES, Label.cleanAliases("x", (1..20).map { "a$it" }).size)
        assertEquals(Label.MAX_NAME, Label.cleanAliases("x", listOf("y".repeat(99))).single().length)
    }

    @Test
    fun aliasesSurviveJsonAndBadOnesAreDropped() {
        val json = """[{"id":"g","name":"Games","aliases":["igre"," ","games","igre","play"],"apps":[]}]"""
        assertEquals(listOf("igre", "play"), LabelJson.decode(json).single().aliases)
        // No aliases: no key, so older files stay the same
        assertFalse(LabelJson.encode(listOf(Label("e", "E", emptyList()))).contains("aliases"))
    }

    @Test
    fun suggestionsGoToTheLabelWithThatOtherName() {
        val g1 = LabelApp("com.example.g1", 0)
        val g2 = LabelApp("com.example.g2", 0)
        val existing = listOf(Label("i", "Igre", listOf(g1), aliases = listOf("Games")), Label("a", "Pomoćnici", listOf(), aliases = listOf("AI")))
        val result = AutoLabels.suggest(listOf(
            AutoLabels.Candidate(g1, ApplicationInfo.CATEGORY_GAME),
            AutoLabels.Candidate(g2, ApplicationInfo.CATEGORY_GAME),
            AutoLabels.Candidate(LabelApp("com.example.g3", 0), ApplicationInfo.CATEGORY_GAME),
            AutoLabels.Candidate(chat, ApplicationInfo.CATEGORY_UNDEFINED),
        ), existing)
        // AI stays first even under the user's own name; Games counts only apps "Igre" doesn't have
        assertEquals(listOf("Pomoćnici" to listOf(chat), "Igre" to listOf(g2, LabelApp("com.example.g3", 0))), result)
    }

    @Test
    fun findPrefersANameOverAnotherLabelsAlias() {
        val list = listOf(Label("x", "Play", emptyList()), Label("y", "Games", emptyList(), aliases = listOf("play")))
        assertEquals("x", Label.find(list, " PLAY ")?.id)
        assertEquals("y", Label.find(list, "games")?.id)
        assertNull(Label.find(list, "none"))
    }

    @Test
    fun matchingLabelsFollowTheHashWord() {
        assertNull(LabelMatch.matchingLabels(labels, "games"))
        assertEquals(listOf("a", "g", "e"), LabelMatch.matchingLabels(labels, "#")?.map { it.id })
        assertEquals(listOf("g"), LabelMatch.matchingLabels(labels, "#igr")?.map { it.id })
    }

    @Test
    fun aliasIsOfferedOnlyWhenNoLabelMatches() {
        assertEquals("zzz", LabelMatch.aliasOffer(labels, "#zzz"))
        assertEquals("Board night", LabelMatch.aliasOffer(labels, "#Board night ")) // spaces trimmed, case kept
        assertNull(LabelMatch.aliasOffer(labels, "#ai"))      // a label matches
        assertNull(LabelMatch.aliasOffer(labels, "#z"))       // too short
        assertNull(LabelMatch.aliasOffer(labels, "zzz"))      // not a label search
        assertNull(LabelMatch.aliasOffer(emptyList(), "#zzz")) // no label to add it to
    }

    @Test
    fun builtInAliasesBelongToSuggestedLabels() {
        val suggestable = setOf(AutoLabels.AI) + (0..20).mapNotNull { AutoLabels.nameFor(it) }
        assertTrue(AutoLabels.ALIASES.keys.all { it in suggestable })
        // None repeats its label's name, and they survive cleaning
        AutoLabels.ALIASES.forEach { (name, aliases) -> assertEquals(aliases, Label.cleanAliases(name, aliases)) }
    }

    @Test
    fun categoriesBecomeLabelNames() {
        assertEquals("Games", AutoLabels.nameFor(ApplicationInfo.CATEGORY_GAME))
        assertEquals("Music", AutoLabels.nameFor(ApplicationInfo.CATEGORY_AUDIO))
        assertEquals("Productivity", AutoLabels.nameFor(ApplicationInfo.CATEGORY_PRODUCTIVITY))
        assertNull(AutoLabels.nameFor(ApplicationInfo.CATEGORY_UNDEFINED))
        assertNull(AutoLabels.nameFor(ApplicationInfo.CATEGORY_ACCESSIBILITY))
    }

    @Test
    fun suggestionsPutAiFirstThenBySize() {
        val g1 = LabelApp("com.example.g1", 0)
        val g2 = LabelApp("com.example.g2", 0)
        val news = LabelApp("com.example.news", 0)
        val candidates = listOf(
            AutoLabels.Candidate(news, ApplicationInfo.CATEGORY_NEWS),
            AutoLabels.Candidate(g1, ApplicationInfo.CATEGORY_GAME),
            AutoLabels.Candidate(g2, ApplicationInfo.CATEGORY_GAME),
            // An AI app that also calls itself Productivity gets both
            AutoLabels.Candidate(chat, ApplicationInfo.CATEGORY_PRODUCTIVITY),
            AutoLabels.Candidate(LabelApp("com.example.plain", 0), ApplicationInfo.CATEGORY_UNDEFINED),
        )
        val result = AutoLabels.suggest(candidates, emptyList())
        assertEquals(listOf("AI", "Games", "News", "Productivity"), result.map { it.first })
        assertEquals(listOf(chat), result.first().second)
    }

    @Test
    fun suggestionsSkipWhatIsAlreadyLabelledAndKeepTheUsersSpelling() {
        val g1 = LabelApp("com.example.g1", 0)
        val g2 = LabelApp("com.example.g2", 0)
        val existing = listOf(Label("x", "games", listOf(g1)), Label("y", "ai", listOf(chat)))
        val result = AutoLabels.suggest(listOf(
            AutoLabels.Candidate(g1, ApplicationInfo.CATEGORY_GAME),
            AutoLabels.Candidate(g2, ApplicationInfo.CATEGORY_GAME),
            AutoLabels.Candidate(chat, ApplicationInfo.CATEGORY_UNDEFINED),
        ), existing)
        assertEquals(listOf("games" to listOf(g2)), result)
    }
}
