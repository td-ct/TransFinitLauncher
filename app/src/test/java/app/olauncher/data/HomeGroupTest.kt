package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGroupTest {

    private val mail = HomeTile.App(label = "Mail", packageName = "com.mail", activityClassName = "", user = "UserHandle{0}")
    private val chat = HomeTile.App(label = "Chat", packageName = "com.chat", activityClassName = "", user = "UserHandle{0}")
    private val work = HomeTile.Group(label = "Arbeit")

    @Test
    fun insertAboveKeepsOrder() {
        val group = HomeTile.Group("E-Mail", listOf(mail, chat))

        val result = group.insertAt(0, work)

        assertEquals(listOf(work, mail, chat), result.children)
    }

    @Test
    fun insertBelowLastTile() {
        val group = HomeTile.Group("E-Mail", listOf(mail, chat))

        val result = group.insertAt(2, work)

        assertEquals(listOf(mail, chat, work), result.children)
    }

    @Test
    fun insertClampsOutOfRangeIndex() {
        val group = HomeTile.Group("E-Mail", listOf(mail))

        assertEquals(listOf(mail, work), group.insertAt(7, work).children)
        assertEquals(listOf(work, mail), group.insertAt(-3, work).children)
    }

    @Test
    fun removingMiddleTileKeepsRemainingOrder() {
        val group = HomeTile.Group("E-Mail", listOf(mail, work, chat))

        val result = group.removeAt(1)

        assertEquals(listOf(mail, chat), result.children)
    }

    @Test
    fun removingOutOfRangeIndexChangesNothing() {
        val group = HomeTile.Group("E-Mail", listOf(mail))

        assertEquals(listOf(mail), group.removeAt(4).children)
        assertEquals(listOf(mail), group.removeAt(-1).children)
    }

    @Test
    fun groupAtFollowsNestedPath() {
        val leaf = HomeTile.Group("Privat", listOf(mail))
        val nested = HomeTile.Group("Arbeit", listOf(work.copy(children = listOf(leaf))))

        assertEquals(leaf, nested.groupAt(listOf(0, 0)))
        assertEquals(nested, nested.groupAt(emptyList()))
    }

    @Test
    fun groupAtReturnsNullForAppOrMissingIndex() {
        val nested = HomeTile.Group("Arbeit", listOf(mail))

        assertNull(nested.groupAt(listOf(0)))
        assertNull(nested.groupAt(listOf(3)))
    }

    @Test
    fun updateGroupAtTransformsNestedGroupOnly() {
        val inner = HomeTile.Group("Büro", listOf(mail))
        val root = HomeTile.Group("E-Mail", listOf(chat, work.copy(children = listOf(inner))))

        val updated = root.updateGroupAt(listOf(1, 0)) { it.insertAt(1, mail) }

        assertEquals(listOf(mail, mail), (updated.groupAt(listOf(1, 0)))?.children)
        assertEquals(chat, updated.children.first())
    }

    @Test
    fun updateGroupAtMissingPathLeavesTreeUntouched() {
        val root = HomeTile.Group("E-Mail", listOf(chat))

        assertEquals(root, root.updateGroupAt(listOf(2, 0)) { it.insertAt(0, mail) })
    }

    @Test
    fun tileAtFollowsTilePath() {
        val root = HomeTile.Group("E-Mail", listOf(chat, work.copy(children = listOf(mail))))

        assertEquals(chat, root.tileAt(listOf(0)))
        assertEquals(mail, root.tileAt(listOf(1, 0)))
        assertNull(root.tileAt(emptyList()))
        assertNull(root.tileAt(listOf(4)))
    }

    @Test
    fun updateTileAtWritesIntoNestedGroup() {
        val root = HomeTile.Group("E-Mail", listOf(chat, work.copy(children = listOf(mail))))

        val updated = root.updateTileAt(listOf(1, 0)) { HomeTile.Empty }

        assertEquals(HomeTile.Empty, updated.tileAt(listOf(1, 0)))
        assertEquals(chat, updated.tileAt(listOf(0)))
    }

    @Test
    fun updateTileAtLeavesTreeUntouchedForMissingPath() {
        val root = HomeTile.Group("E-Mail", listOf(chat))

        assertEquals(root, root.updateTileAt(listOf(0, 1)) { HomeTile.Empty })
        assertEquals(root, root.updateTileAt(emptyList()) { HomeTile.Empty })
    }

    @Test
    fun movePullsTheOtherTilesAlong() {
        val group = HomeTile.Group("A", listOf(mail, HomeTile.Empty, chat))

        assertEquals(
            listOf(HomeTile.Empty, mail, chat),
            group.move(0, 1).children,
        )
        assertEquals(
            listOf(chat, mail, HomeTile.Empty),
            group.move(2, 0).children,
        )
    }

    @Test
    fun moveIgnoresImpossibleTargets() {
        val group = HomeTile.Group("A", listOf(mail, chat))
        val single = HomeTile.Group("A", listOf(mail))

        assertEquals(group, group.move(0, 0))
        assertEquals(group, group.move(0, 5))
        assertEquals(group, group.move(-1, 0))
        assertEquals(single, single.move(0, 1))
    }

    @Test
    fun codecRoundTripsNestedGroups() {
        val slots = mapOf(
            1 to HomeTile.Group("E-Mail", listOf(mail, HomeTile.Empty, HomeTile.Group("Arbeit", listOf(chat)))),
            5 to HomeTile.Group("Tools"),
        )

        val encoded = HomeGroupCodec.encode(slots)

        assertEquals(slots, HomeGroupCodec.decode(encoded))
    }

    @Test
    fun codecKeepsShortcutTiles() {
        val shortcut = HomeTile.App(
            label = "Chat-Verlauf",
            packageName = "com.chat",
            activityClassName = "",
            user = "UserHandle{0}",
            isShortcut = true,
            shortcutId = "shortcut-id",
        )
        val slots = mapOf(3 to HomeTile.Group("Chats", listOf(shortcut)))

        assertEquals(slots, HomeGroupCodec.decode(HomeGroupCodec.encode(slots)))
    }

    @Test
    fun appSlotCodecRoundTripsRegularAppsAndShortcuts() {
        val shortcut = mail.copy(isShortcut = true, shortcutId = "shortcut-id")
        val slots = mapOf(1 to mail, 9 to chat, 27 to shortcut)

        val decoded = HomeGroupCodec.decodeApps(HomeGroupCodec.encodeApps(slots))

        assertEquals(slots, decoded)
    }

    @Test
    fun appSlotCodecIgnoresGroupsAndBrokenInput() {
        val group = """{"9":{"type":"group","label":"G","children":[]}}"""
        assertTrue(HomeGroupCodec.decodeApps(group).isEmpty())
        assertTrue(HomeGroupCodec.decodeApps("not json").isEmpty())
    }

    @Test
    fun codecIgnoresBrokenInput() {
        assertTrue(HomeGroupCodec.decode(null).isEmpty())
        assertTrue(HomeGroupCodec.decode("").isEmpty())
        assertTrue(HomeGroupCodec.decode("not json").isEmpty())
        assertTrue(HomeGroupCodec.decode("""{"x":{"type":"group","label":"A"}}""").isEmpty())
    }
}
