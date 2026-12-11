package app.olauncher.helper

import app.olauncher.data.WallpaperInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PublicDomainWallpaperTest {

    private fun candidate(url: String) = WallpaperCandidate(
        imageUrl = url,
        info = WallpaperInfo(
            title = url,
            creator = "",
            license = "",
            sourcePage = "",
            provider = "Openverse",
            imageUrl = url,
        ),
    )

    @Test
    fun pageCountIsReadFromTheResponse() {
        assertEquals(42, PublicDomainWallpaper.parsePageCount(JSONObject("""{"page_count":42}""")))
    }

    @Test
    fun aMissingPageCountFallsBackToTheFirstPage() {
        assertEquals(0, PublicDomainWallpaper.parsePageCount(JSONObject("""{"results":[]}""")))
    }

    @Test
    fun theRandomPageStaysInsideTheResultSet() {
        val random = Random(7)
        repeat(200) {
            val page = PublicDomainWallpaper.randomOpenversePage(17, random)
            assertTrue("page $page out of range", page in 1..17)
        }
    }

    @Test
    fun anUnknownPageCountUsesTheFirstPage() {
        assertEquals(1, PublicDomainWallpaper.randomOpenversePage(0))
        assertEquals(1, PublicDomainWallpaper.randomOpenversePage(1))
    }

    @Test
    fun deepPagingIsCapped() {
        val random = Random(11)
        repeat(100) {
            val page = PublicDomainWallpaper.randomOpenversePage(10_000, random)
            assertTrue("page $page above the cap", page in 1..100)
        }
    }

    @Test
    fun differentPagesAreReached() {
        val random = Random(3)
        val pages = (1..50).map { PublicDomainWallpaper.randomOpenversePage(80, random) }.toSet()

        assertTrue("only ${pages.size} different pages", pages.size > 20)
    }

    @Test
    fun theCacheKeyFollowsCategoryAndKeyword() {
        val category = WallpaperCategory("photograph", 0, "photograph")

        assertEquals("photograph|flowers", PublicDomainWallpaper.openverseCacheKey(category, " Flowers "))
        assertEquals("|", PublicDomainWallpaper.openverseCacheKey(WallpaperCategory("", 0, ""), ""))
    }

    @Test
    fun theCurrentImageIsSkipped() {
        val candidates = listOf(candidate("a"), candidate("b"))

        val result = PublicDomainWallpaper.withoutCurrent(candidates, "a")

        assertEquals(listOf("b"), result.map { it.imageUrl })
    }

    @Test
    fun aSingleCandidateIsKeptWhenItIsTheCurrentOne() {
        val only = listOf(candidate("only"))

        val result = PublicDomainWallpaper.withoutCurrent(only, "only")

        assertEquals(listOf("only"), result.map { it.imageUrl })
    }

    @Test
    fun recentlyUsedImagesAreAvoided() {
        val candidates = listOf(candidate("used-1"), candidate("fresh"))
        PublicDomainWallpaper.rememberUsed("used-1")

        val result = PublicDomainWallpaper.withoutCurrent(candidates, "")

        assertEquals(listOf("fresh"), result.map { it.imageUrl })
        assertFalse(result.any { it.imageUrl == "used-1" })
    }
}
