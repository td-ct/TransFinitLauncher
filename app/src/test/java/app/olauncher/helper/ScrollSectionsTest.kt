package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollSectionsTest {

    @Test
    fun groupsByFirstCharacter() {
        val sections = scrollSections(listOf("Anton", "Berta", "Bora", "123", "#tag"))

        assertEquals(
            listOf(
                ScrollSection("A", 0),
                ScrollSection("B", 1),
                ScrollSection("1", 3),
                ScrollSection("#", 4),
            ),
            sections,
        )
    }

    @Test
    fun emptyLabelsAreSkipped() {
        val sections = scrollSections(listOf("", "   ", "Anton"))

        assertEquals(listOf(ScrollSection("A", 2)), sections)
    }

    @Test
    fun emptyListHasNoSections() {
        assertTrue(scrollSections(emptyList()).isEmpty())
    }

    @Test
    fun keyUsesUppercaseLetterDigitOrHash() {
        assertEquals("A", scrollSectionKey("anton"))
        assertEquals("Z", scrollSectionKey("Zebra"))
        assertEquals("9", scrollSectionKey("9lives"))
        assertEquals("#", scrollSectionKey("_under"))
        assertEquals("", scrollSectionKey("  "))
    }

    @Test
    fun repeatedKeyIsOnlyListedOnce() {
        val sections = scrollSections(listOf("Anton", "Berta", "Anton2", "_x"))

        assertEquals(listOf(ScrollSection("A", 0), ScrollSection("B", 1), ScrollSection("#", 3)), sections)
    }

    @Test
    fun everySectionPointsAtItsFirstItem() {
        val labels = listOf("Anna", "Anton", "Bea", "Cem", "Cora", "Dora")

        val sections = scrollSections(labels)

        sections.forEach { section ->
            assertEquals(section.label, scrollSectionKey(labels[section.position]))
        }
        assertEquals(listOf("A", "B", "C", "D"), sections.map { it.label })
    }
}
