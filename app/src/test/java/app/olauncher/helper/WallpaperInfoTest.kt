package app.olauncher.helper

import app.olauncher.data.WallpaperInfo
import app.olauncher.data.WallpaperInfoCodec
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperInfoTest {

    @Test
    fun codecRoundTripsAllFields() {
        val info = WallpaperInfo(
            title = "The Harvesters",
            creator = "Pieter Bruegel the Elder, 1565",
            license = "Public domain",
            sourcePage = "https://www.metmuseum.org/art/collection/search/435809",
            provider = "The Metropolitan Museum of Art",
            imageUrl = "https://images.metmuseum.org/harvesters.jpg",
        )

        assertEquals(info, WallpaperInfoCodec.decode(WallpaperInfoCodec.encode(info)))
    }

    @Test
    fun codecRejectsEmptyAndBrokenInput() {
        assertNull(WallpaperInfoCodec.decode(null))
        assertNull(WallpaperInfoCodec.decode(""))
        assertNull(WallpaperInfoCodec.decode("not json"))
        assertNull(WallpaperInfoCodec.decode("""{"title":"","creator":""}"""))
    }

    @Test
    fun detailsJoinCreatorLicenseAndProvider() {
        val info = WallpaperInfo(creator = "Jane Doe", license = "CC0 1.0", provider = "Openverse")

        assertEquals("Jane Doe · CC0 1.0 · Openverse", info.details)
    }

    @Test
    fun detailsSkipMissingFields() {
        assertEquals("Openverse", WallpaperInfo(provider = "Openverse").details)
    }

    @Test
    fun onlyHttpSourcePagesAreLinkable() {
        assertTrue(WallpaperInfo(sourcePage = "https://example.org/a").hasSourcePage)
        assertEquals(false, WallpaperInfo(sourcePage = "").hasSourcePage)
    }

    @Test
    fun openverseResultKeepsTitleCreatorLicenseAndPage() {
        val json = JSONObject(
            """
            {
              "title": "Sunset over the sea",
              "creator": "Jane Doe",
              "license": "cc0",
              "license_version": "1.0",
              "foreign_landing_url": "https://wordpress.org/openverse/image/abc",
              "detail_url": "https://api.openverse.org/v1/images/abc/",
              "url": "https://live.staticflickr.com/1/sunset.jpg",
              "source": "flickr"
            }
            """.trimIndent()
        )

        val candidate = PublicDomainWallpaper.parseOpenverseResult(json)

        assertNotNull(candidate)
        candidate!!
        assertEquals("https://live.staticflickr.com/1/sunset.jpg", candidate.imageUrl)
        assertEquals("Sunset over the sea", candidate.info.title)
        assertEquals("Jane Doe", candidate.info.creator)
        assertEquals("CC0 1.0", candidate.info.license)
        assertEquals("https://wordpress.org/openverse/image/abc", candidate.info.sourcePage)
        assertEquals("flickr", candidate.info.provider)
    }

    @Test
    fun openverseResultFallsBackToDetailUrlAndProvider() {
        val json = JSONObject(
            """
            {
              "title": "",
              "license": "pdm",
              "detail_url": "https://api.openverse.org/v1/images/xyz/",
              "url": "https://example.org/x.jpg"
            }
            """.trimIndent()
        )

        val candidate = PublicDomainWallpaper.parseOpenverseResult(json)!!

        assertEquals("https://api.openverse.org/v1/images/xyz/", candidate.info.sourcePage)
        assertEquals("Openverse", candidate.info.provider)
        assertEquals("PDM", candidate.info.license)
    }

    @Test
    fun openverseResultWithoutHttpImageIsSkipped() {
        assertNull(PublicDomainWallpaper.parseOpenverseResult(JSONObject("""{"title":"x"}""")))
        assertNull(
            PublicDomainWallpaper.parseOpenverseResult(
                JSONObject("""{"title":"x","url":"ftp://example.org/a.jpg"}""")
            )
        )
    }

    @Test
    fun parseOpenverseLimitsCandidates() {
        val results = JSONArray()
        repeat(20) { index ->
            results.put(
                JSONObject()
                    .put("title", "Image $index")
                    .put("url", "https://example.org/$index.jpg")
            )
        }
        val json = JSONObject().put("results", results)

        val candidates = PublicDomainWallpaper.parseOpenverse(json)

        assertEquals(6, candidates.size)
        assertTrue(candidates.all { it.imageUrl.startsWith("https://example.org/") })
    }

    @Test
    fun metObjectUsesArtistImageAndObjectUrl() {
        val json = JSONObject(
            """
            {
              "objectID": 435809,
              "title": "The Harvesters",
              "artistDisplayName": "Pieter Bruegel the Elder",
              "objectDate": "1565",
              "isPublicDomain": true,
              "primaryImage": "https://images.metmuseum.org/harvesters.jpg",
              "primaryImageSmall": "https://images.metmuseum.org/harvesters-small.jpg",
              "objectURL": "https://www.metmuseum.org/art/collection/search/435809"
            }
            """.trimIndent()
        )

        val candidate = PublicDomainWallpaper.parseMetObject(json, 435809)!!

        assertEquals("https://images.metmuseum.org/harvesters.jpg", candidate.imageUrl)
        assertEquals("The Harvesters", candidate.info.title)
        assertEquals("Pieter Bruegel the Elder, 1565", candidate.info.creator)
        assertEquals("Public domain", candidate.info.license)
        assertEquals("https://www.metmuseum.org/art/collection/search/435809", candidate.info.sourcePage)
        assertEquals("The Metropolitan Museum of Art", candidate.info.provider)
    }

    @Test
    fun metObjectFallsBackToSmallImageAndCollectionUrl() {
        val json = JSONObject(
            """
            {
              "title": "Vase",
              "primaryImageSmall": "https://images.metmuseum.org/vase-small.jpg",
              "isPublicDomain": false
            }
            """.trimIndent()
        )

        val candidate = PublicDomainWallpaper.parseMetObject(json, 42)!!

        assertEquals("https://images.metmuseum.org/vase-small.jpg", candidate.imageUrl)
        assertEquals("https://www.metmuseum.org/art/collection/search/42", candidate.info.sourcePage)
        assertEquals("", candidate.info.license)
    }

    @Test
    fun metObjectWithoutImageIsSkipped() {
        assertNull(PublicDomainWallpaper.parseMetObject(JSONObject("""{"title":"No image"}"""), 1))
    }
}
