package com.example.paintmusic.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppUpdateVersionTest {
    @Test
    fun comparesStandardSemverAndPrefix() {
        assertTrue(compareReleaseVersions("0.1.0", "v0.1.1") < 0)
        assertTrue(compareReleaseVersions("v0.1.9", "v0.1.10") < 0)
        assertTrue(compareReleaseVersions("0.1.10", "0.2.0") < 0)
        assertEquals(0, compareReleaseVersions("v1.0", "1.0.0"))
        assertTrue(compareReleaseVersions("1.0", "v0.1.0") > 0)
    }

    @Test
    fun handlesPreReleasesAndInvalidValues() {
        assertTrue(compareReleaseVersions("v0.2.0-beta.1", "v0.2.0") < 0)
        assertTrue(compareReleaseVersions("v0.2.0-beta.2", "v0.2.0-beta.10") < 0)
        assertTrue(compareReleaseVersions("v0.2.0", "v0.2.0-rc.1") > 0)
        assertEquals(0, compareReleaseVersions("dev", "v0.1.0"))
    }
}
