package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchMatcherTest {
    @Test
    fun `exact case-insensitive substring matches`() {
        assertTrue(appLabelMatches("Camera", "cam"))
        assertTrue(appLabelMatches("Camera", "CAMERA"))
    }

    @Test
    fun `no match when query is not a substring at all`() {
        assertFalse(appLabelMatches("Camera", "xyz"))
    }

    @Test
    fun `query is trimmed before the plain substring check`() {
        assertTrue(appLabelMatches("Camera", "  cam  "))
    }

    @Test
    fun `diacritics are ignored — cafe matches Café`() {
        assertTrue(appLabelMatches("Café", "cafe"))
    }

    @Test
    fun `diacritics in the query are also normalised`() {
        assertTrue(appLabelMatches("Cafe", "café"))
    }

    @Test
    fun `separator characters are ignored on both sides`() {
        assertTrue(appLabelMatches("Google Maps", "googlemaps"))
        assertTrue(appLabelMatches("Google-Maps", "google maps"))
        assertTrue(appLabelMatches("Sam's App", "sams app"))
    }

    @Test
    fun `blank query matches everything, via plain substring semantics`() {
        // String.contains("") is always true — this mirrors the pre-existing behaviour
        // exactly (not a new edge case introduced by extracting this function). The
        // production caller (AppDrawerAdapter) never reaches this path with a blank
        // query: it shows the unfiltered list instead via its own isNullOrBlank() guard.
        assertTrue(appLabelMatches("Camera", ""))
        assertTrue(appLabelMatches("Camera", "   "))
    }

    @Test
    fun `normalized match still requires real content, not just separators`() {
        // A query of only separator characters normalizes to an empty string,
        // which must not vacuously match every label via the fallback path.
        assertFalse(appLabelMatches("Camera", "---"))
    }

    @Test
    fun `ranks go from exact to prefix to word start to contains`() {
        assertEquals(SEARCH_RANK_EXACT, appLabelMatchRank("Camera", "camera"))
        assertEquals(SEARCH_RANK_PREFIX, appLabelMatchRank("Camera Pro", "cam"))
        assertEquals(SEARCH_RANK_WORD_START, appLabelMatchRank("Google Camera", "cam"))
        assertEquals(SEARCH_RANK_CONTAINS, appLabelMatchRank("MyCamera", "cam"))
        assertEquals(NO_SEARCH_MATCH, appLabelMatchRank("Phone", "cam"))
    }

    @Test
    fun `exact match is listed before similar matches`() {
        val apps = listOf("Camera Pro", "Camera", "Google Camera", "MyCamera")
        assertEquals(
            listOf("Camera", "Camera Pro", "Google Camera", "MyCamera"),
            rankedSearchResults(apps, "camera") { it },
        )
    }

    @Test
    fun `Chrome prefix match precedes similar Chr typo matches`() {
        val apps = listOf(
            "charge it easy",
            "Charge",
            "ChatGPT",
            "CHECK24",
            "Chess Master",
            "chunkx",
            "Cicero+",
            "Chrome",
            "Crossy Road",
        )

        val results = rankedSearchResults(apps, "Chr") { it }

        assertEquals("Chrome", results.first())
        assertTrue(results.indexOf("Chrome") < results.indexOf("Charge"))
    }

    @Test
    fun `a typo still finds the app`() {
        // missing character, swapped characters, one wrong character
        assertTrue(appLabelMatches("Google", "gogle"))
        assertTrue(appLabelMatches("Google", "gogole"))
        assertTrue(appLabelMatches("WhatsApp", "watsapp"))
        assertTrue(appLabelMatches("Instagram", "instagarm"))
    }

    @Test
    fun `a typo match is listed below every real match`() {
        val apps = listOf("Google", "Gogle Notes")
        assertEquals(listOf("Gogle Notes", "Google"), rankedSearchResults(apps, "gogle") { it })
    }

    @Test
    fun `a typo match is listed below an exact match`() {
        val apps = listOf("Google Maps", "Google")
        assertEquals(listOf("Google", "Google Maps"), rankedSearchResults(apps, "google") { it })
    }

    @Test
    fun `short and unrelated queries do not match fuzzily`() {
        assertEquals(NO_SEARCH_MATCH, appLabelMatchRank("Camera", "xyz"))
        assertEquals(NO_SEARCH_MATCH, appLabelMatchRank("Camera", "cm"))
    }

    @Test
    fun `blank query keeps the original order`() {
        val apps = listOf("Zebra", "Alpha")
        assertEquals(apps, rankedSearchResults(apps, "  ") { it })
    }

    @Test
    fun `matches of the same rank are sorted by label`() {
        val apps = listOf("Maps Beta", "Maps Alpha")
        assertEquals(listOf("Maps Alpha", "Maps Beta"), rankedSearchResults(apps, "maps") { it })
    }
}
