package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeNavigationTest {

    private val mail = HomeTile.App(
        label = "Mail",
        packageName = "com.mail",
        activityClassName = "com.mail.MainActivity",
        user = "UserHandle{0}",
    )
    private val chat = HomeTile.App(
        label = "Chat",
        packageName = "com.chat",
        activityClassName = "com.chat.MainActivity",
        user = "UserHandle{0}",
    )

    @Test
    fun findsTopLevelApp() {
        val location = findHomeApp(
            mapOf(3 to mail),
            HomeAppIdentity("com.mail", "UserHandle{0}", "com.mail.MainActivity"),
        )

        assertEquals(HomeAppLocation.TopLevel(3), location)
    }

    @Test
    fun findsAppInNestedGroupWithParentPathAndIndex() {
        val root = HomeTile.Group(
            "Root",
            listOf(
                HomeTile.Empty,
                HomeTile.Group("Nested", listOf(chat, mail)),
            ),
        )

        val location = findHomeApp(
            mapOf(4 to root),
            HomeAppIdentity("com.mail", "UserHandle{0}", "com.mail.MainActivity"),
        )

        assertEquals(HomeAppLocation.InGroup(4, listOf(1), 1), location)
    }

    @Test
    fun matchesAiTilesWithBlankUserAndActivity() {
        val aiTile = mail.copy(user = "", activityClassName = "")

        assertTrue(aiTile.matches(HomeAppIdentity("com.mail", "UserHandle{0}", "com.mail.MainActivity")))
    }

    @Test
    fun doesNotMatchDifferentShortcutOrPackage() {
        val shortcut = mail.copy(isShortcut = true, shortcutId = "one")

        assertNull(findHomeApp(mapOf(1 to shortcut), HomeAppIdentity("com.mail", "UserHandle{0}")))
        assertNull(findHomeApp(mapOf(1 to mail), HomeAppIdentity("com.other", "UserHandle{0}")))
    }

    @Test
    fun freshInstallKeepsEightVisibleEmptySlots() {
        assertEquals((1..8).toList(), homeVisibleSlots(emptySet(), 8, 256))
    }

    @Test
    fun eightOccupiedSlotsDoNotCreateAnEmptyNinthSlot() {
        val visible = homeVisibleSlots((1..8).toSet(), 8, 256)

        assertEquals((1..8).toList(), visible)
        assertEquals(1, homePageCount(visible.size, 8))
    }

    @Test
    fun fullPageDoesNotFillGapsWithAdditionalEmptySlots() {
        val occupied = setOf(1, 2, 4, 5, 6, 7, 8, 9)
        val visible = homeVisibleSlots(occupied, 8, 256)

        assertEquals(occupied.sorted(), visible)
        assertEquals(1, homePageCount(visible.size, 8))
    }

    @Test
    fun freeGapIsFilledOnlyWhenThePageHasFewerThanEightOccupiedSlots() {
        val visible = homeVisibleSlots((1..7).toSet(), 8, 256)

        assertEquals((1..8).toList(), visible)
        assertEquals(1, homePageCount(visible.size, 8))
    }

    @Test
    fun nineOccupiedSlotsPageWithoutAnySyntheticEmptySlot() {
        val visible = homeVisibleSlots((1..9).toSet(), 8, 256)

        assertEquals((1..9).toList(), visible)
        assertEquals(2, homePageCount(visible.size, 8))
    }

    @Test
    fun explicitAddFindsFirstEmptySlotWithoutAddingItToVisibleSlots() {
        val occupied = (1..8).toSet()

        assertEquals(9, firstEmptyHomeSlot(occupied, 256))
        assertEquals((1..8).toList(), homeVisibleSlots(occupied, 8, 256))
        assertEquals(3, firstEmptyHomeSlot(setOf(1, 2, 4), 256))
        assertNull(firstEmptyHomeSlot((1..8).toSet(), 8))
    }

    @Test
    fun computesPagesWithLastSlotReservedForPager() {
        assertEquals(1, homePageCount(0, 8))
        assertEquals(1, homePageCount(8, 8))
        assertEquals(2, homePageCount(9, 8))
        assertEquals(3, homePageCount(15, 8))
        assertEquals(0, homePageForIndex(6, 15, 8))
        assertEquals(1, homePageForIndex(7, 15, 8))
        assertEquals(2, homePageForIndex(14, 15, 8))
        assertEquals(0, homePageForIndex(20, 15, 8))
    }
}
