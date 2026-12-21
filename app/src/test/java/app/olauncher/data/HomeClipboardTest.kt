package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeClipboardTest {

    private val mail = HomeTile.App("Mail", "com.mail", "", "UserHandle{0}")
    private val chat = HomeTile.App("Chat", "com.chat", "", "UserHandle{0}")
    private val work = HomeTile.App("Work", "com.work", "", "UserHandle{0}")

    @Test
    fun copySlotKeepsSourceAndShiftsTarget() {
        val result = transferSlotTile(
            mapOf(1 to mail, 2 to chat, 3 to work),
            sourceSlot = 1,
            targetSlot = 2,
            tile = mail,
            mode = TileTransferMode.COPY,
            maxSlots = 8,
        )

        assertEquals(mail, result[1])
        assertEquals(mail, result[2])
        assertEquals(chat, result[3])
        assertEquals(work, result[4])
    }

    @Test
    fun cutSlotMatchesCopyFollowedBySourceRemoval() {
        val original = mapOf(1 to mail, 2 to chat, 3 to work)
        val copied = transferSlotTile(original, 2, 1, chat, TileTransferMode.COPY, 8)
        val cut = transferSlotTile(original, 2, 1, chat, TileTransferMode.CUT, 8)

        assertEquals(HomeTile.Empty, cut[3])
        assertEquals(copied[1], cut[1])
        assertEquals(copied[2], cut[2])
        assertEquals(copied[4], cut[4])
    }

    @Test
    fun slotInsertPreservesThePreviousLastTile() {
        val original = (1..8).associateWith { slot ->
            mail.copy(label = "App$slot", packageName = "com.app$slot")
        }

        val result = transferSlotTile(original, null, 8, mail, TileTransferMode.COPY, 9)

        assertEquals(mail, result[8])
        assertEquals(original[8], result[9])
    }

    @Test
    fun slotInsertDoesNotOverwriteWhenMaxSlotsIsReached() {
        val original = (1..8).associateWith { slot ->
            mail.copy(label = "App$slot", packageName = "com.app$slot")
        }

        val result = transferSlotTile(original, null, 8, mail, TileTransferMode.COPY, 8)

        assertEquals(original, result)
    }

    @Test
    fun copyChildKeepsSourceAndInsertsBeforeTarget() {
        val group = HomeTile.Group("Root", listOf(mail, chat, work))

        val result = requireNotNull(transferChild(group, listOf(0), listOf(2), mail, TileTransferMode.COPY))

        assertEquals(listOf(mail, chat, mail, work), result.children)
    }

    @Test
    fun cutChildMatchesCopyFollowedBySourceRemoval() {
        val group = HomeTile.Group("Root", listOf(mail, chat, work))
        val copied = requireNotNull(transferChild(group, listOf(0), listOf(2), mail, TileTransferMode.COPY))

        val result = requireNotNull(transferChild(group, listOf(0), listOf(2), mail, TileTransferMode.CUT))

        assertEquals(copied.removeAt(0).children, result.children)
        assertEquals(listOf(chat, mail, work), result.children)
    }

    @Test
    fun cutChildAdjustsSourceWhenTargetIsEarlier() {
        val group = HomeTile.Group("Root", listOf(mail, chat, work))

        val result = requireNotNull(transferChild(group, listOf(2), listOf(0), work, TileTransferMode.CUT))

        assertEquals(listOf(work, mail, chat), result.children)
    }

    @Test
    fun movingGroupIntoOwnDescendantIsRejected() {
        val group = HomeTile.Group(
            "Root",
            listOf(HomeTile.Group("Child", listOf(mail)), chat),
        )

        val result = transferChild(group, listOf(0), listOf(0, 1), group.children[0], TileTransferMode.CUT)

        assertNull(result)
    }

    @Test
    fun removeSlotTileCompactsLaterSlots() {
        val slots = mapOf(1 to mail, 2 to chat, 3 to work)

        val result = removeSlotTile(slots, 2)

        assertEquals(mail, result[1])
        assertEquals(work, result[2])
        assertEquals(HomeTile.Empty, result[3])
    }

    @Test
    fun removeEmptyGapCompactsLaterSlots() {
        val slots = mapOf(1 to mail, 2 to HomeTile.Empty, 3 to chat, 4 to work)

        val result = removeSlotTile(slots, 2)

        assertEquals(mail, result[1])
        assertEquals(chat, result[2])
        assertEquals(work, result[3])
        assertEquals(HomeTile.Empty, result[4])
    }

    @Test
    fun removeLastOccupiedSlotClearsIt() {
        val result = removeSlotTile(mapOf(1 to mail, 2 to chat), 2)

        assertEquals(mail, result[1])
        assertEquals(HomeTile.Empty, result[2])
    }

    @Test
    fun removeTrailingEmptySlotIsNoOp() {
        val slots = mapOf(1 to mail, 2 to HomeTile.Empty)

        assertEquals(slots, removeSlotTile(slots, 2))
    }
}
