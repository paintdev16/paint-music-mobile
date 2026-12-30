package com.example.paintmusic.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ArtworkImageUrlTest {
    @Test
    fun upgradesCatalogArtworkForTheFullPlayer() {
        val thumbnail = "https://yt3.googleusercontent.com/cover=w120-h120-s-l90-rj?imgmax=1600"

        assertEquals(
            "https://yt3.googleusercontent.com/cover=w1024-h1024-s-l90-rj?imgmax=1600",
            largerArtworkUrl(thumbnail, 960),
        )
    }

    @Test
    fun avoidsABiggerDownloadForAnAdequateThumbnail() {
        val thumbnail = "https://lh3.googleusercontent.com/cover=w120-h120-l90-rj"

        assertNull(largerArtworkUrl(thumbnail, 96))
    }

    @Test
    fun requestsTheLargeVideoThumbnailOnlyForLargeCovers() {
        val thumbnail = "https://i.ytimg.com/vi/BtprzsSbQZ0/hqdefault.jpg"

        assertNull(largerArtworkUrl(thumbnail, 144))
        assertEquals(
            "https://i.ytimg.com/vi/BtprzsSbQZ0/maxresdefault.jpg",
            largerArtworkUrl(thumbnail, 960),
        )
    }

    @Test
    fun leavesOtherHostsAndUnsupportedUrlFormatsAlone() {
        assertNull(largerArtworkUrl("https://lh3.googleusercontent.com.example.org/cover=w120-h120", 960))
        assertNull(largerArtworkUrl("https://lh3.googleusercontent.com/cover", 960))
    }
}
