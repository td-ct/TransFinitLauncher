package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGroupMoveTest {

    private val mail = HomeTile.App(label = "Mail", packageName = "com.mail", activityClassName = "", user = "UserHandle{0}")
    private val chat = HomeTile.App(label = "Chat", packageName = "com.chat", activityClassName = "", user = "UserHandle{0}")
    private val maps = HomeTile.App(label = "Maps", packageName = "com.maps", activityClassName = "", user = "UserHandle{0}")
    private val notes = HomeTile.App(label = "Notes", packageName = "com.notes", activityClassName = "", user = "UserHandle{0}")

    private val root = HomeTile.Group(
        "Home",
        listOf(
            mail,
            HomeTile.Group("Work", listOf(chat)),
            HomeTile.Group("Travel", listOf(maps, HomeTile.Group("Trips", listOf(notes)))),
        ),
    )

    @Test
    fun aTileMovesIntoASiblingGroup() {
        val moved = root.moveTileTo(listOf(0), listOf(1))!!

        assertEquals(listOf(chat, mail), moved.groupAt(listOf(0))!!.children)
        assertTrue(moved.children[1] is HomeTile.Group)
    }

    @Test
    fun aLaterSiblingKeepsItsContents() {
        val moved = root.moveTileTo(listOf(0), listOf(2))!!

        val travel = moved.groupAt(listOf(1))!!
        assertEquals(listOf(maps, HomeTile.Group("Trips", listOf(notes)), mail), travel.children)
    }

    @Test
    fun aTileMovesBackToTheParentLevel() {
        val moved = root.moveTileTo(listOf(1, 0), emptyList())!!

        assertEquals(4, moved.children.size)
        assertEquals(chat, moved.children.last())
        assertEquals(emptyList<HomeTile>(), moved.groupAt(listOf(1))!!.children)
    }

    @Test
    fun aTileMovesIntoANestedGroup() {
        val moved = root.moveTileTo(listOf(0), listOf(2, 1))!!

        val trips = moved.groupAt(listOf(1, 1))!!
        assertEquals(listOf(notes, mail), trips.children)
    }

    @Test
    fun aFullLevelRejectsTheMove() {
        assertNull(root.moveTileTo(listOf(0), listOf(1), maxChildren = 1))
    }

    @Test
    fun aGroupCannotBeMovedIntoItself() {
        assertNull(root.moveTileTo(listOf(2), listOf(2)))
        assertNull(root.moveTileTo(listOf(2), listOf(2, 1)))
    }

    @Test
    fun emptyTilesAndBrokenPathsAreRejected() {
        val withEmpty = HomeTile.Group("Home", listOf(HomeTile.Empty, mail))

        assertNull(withEmpty.moveTileTo(listOf(0), emptyList()))
        assertNull(root.moveTileTo(listOf(9), emptyList()))
        assertNull(root.moveTileTo(emptyList(), emptyList()))
        assertNull(root.moveTileTo(listOf(0), listOf(9)))
    }

    @Test
    fun movingInsideTheSameLevelAppends() {
        val moved = root.moveTileTo(listOf(0), emptyList())!!

        assertEquals(3, moved.children.size)
        assertEquals(mail, moved.children.last())
    }

    @Test
    fun destinationsListNestedGroupsWithTheirPath() {
        val destinations = root.groupDestinations()

        assertEquals(
            listOf(listOf(1), listOf(2), listOf(2, 1)),
            destinations.map { it.first },
        )
        assertEquals(listOf("Work", "Travel", "Travel \u203a Trips"), destinations.map { it.second })
    }
}
