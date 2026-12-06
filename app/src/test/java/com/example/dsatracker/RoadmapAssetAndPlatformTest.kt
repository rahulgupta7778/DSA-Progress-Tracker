package com.example.dsatracker

import com.example.dsatracker.domain.model.PlatformIdentifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RoadmapAssetAndPlatformTest {

    @Test
    fun `platform identifier classifies all supported domains subdomains other and missing urls`() {
        assertEquals(
            PlatformIdentifier.PLATFORM_LEETCODE,
            PlatformIdentifier.identifyFromUrl("https://leetcode.com/problems/two-sum/description/"),
        )
        assertEquals(
            PlatformIdentifier.PLATFORM_LEETCODE,
            PlatformIdentifier.identifyFromUrl("https://www.leetcode.com/problems/two-sum/"),
        )
        assertEquals(
            PlatformIdentifier.PLATFORM_GEEKSFORGEEKS,
            PlatformIdentifier.identifyFromUrl("https://www.geeksforgeeks.org/problems/sum-of-array2326/1"),
        )
        // GFG URL containing raw space in query parameter must still be identified without mutating URL
        assertEquals(
            PlatformIdentifier.PLATFORM_GEEKSFORGEEKS,
            PlatformIdentifier.identifyFromUrl(
                "https://www.geeksforgeeks.org/problems/bleak-numbers1552/1?page=6&category=Bit Magic&sortBy=difficulty",
            ),
        )
        assertEquals(
            PlatformIdentifier.PLATFORM_CODECHEF,
            PlatformIdentifier.identifyFromUrl("https://www.codechef.com/problems/TEST"),
        )
        assertEquals(
            PlatformIdentifier.PLATFORM_CSES,
            PlatformIdentifier.identifyFromUrl("https://cses.fi/problemset/task/1068"),
        )
        assertEquals(
            PlatformIdentifier.PLATFORM_HACKERRANK,
            PlatformIdentifier.identifyFromUrl("https://www.hackerrank.com/challenges/simple-array-sum/problem"),
        )
        assertEquals(
            PlatformIdentifier.PLATFORM_NAUKRI,
            PlatformIdentifier.identifyFromUrl("https://www.naukri.com/code360/problems/test_123"),
        )
        assertEquals(
            PlatformIdentifier.PLATFORM_OTHER,
            PlatformIdentifier.identifyFromUrl("https://codeforces.com/problemset/problem/4/A"),
        )
        assertEquals(PlatformIdentifier.PLATFORM_UNKNOWN, PlatformIdentifier.identifyFromUrl(null))
        assertEquals(PlatformIdentifier.PLATFORM_UNKNOWN, PlatformIdentifier.identifyFromUrl(""))
        assertEquals(PlatformIdentifier.PLATFORM_UNKNOWN, PlatformIdentifier.identifyFromUrl("   "))
        assertEquals(
            PlatformIdentifier.PLATFORM_UNKNOWN,
            PlatformIdentifier.identifyFromUrl("'DSA Sheet Final'!A1"),
        )
    }

    @Test
    fun `isValidHttpUrl accepts http and https urls including raw query spaces and rejects non-http`() {
        assertTrue(
            PlatformIdentifier.isValidHttpUrl(
                "https://www.geeksforgeeks.org/problems/bleak-numbers1552/1?page=6&category=Bit Magic&sortBy=difficulty",
            ),
        )
        assertFalse(PlatformIdentifier.isValidHttpUrl(null))
        assertFalse(PlatformIdentifier.isValidHttpUrl(""))
        assertFalse(PlatformIdentifier.isValidHttpUrl("'DSA Sheet Final'!A1"))
        assertFalse(PlatformIdentifier.isValidHttpUrl("ftp://example.com/file"))
    }

    @Test
    fun `bundled dsa_roadmap json asset exists and contains 502 authentic validated records`() {
        val assetFile = listOf(
            File("src/main/assets/dsa_roadmap.json"),
            File("app/src/main/assets/dsa_roadmap.json"),
        ).firstOrNull { it.exists() }
        assertTrue("Expected bundled asset dsa_roadmap.json to exist", assetFile != null)

        val content = assetFile!!.readText(Charsets.UTF_8)
        assertTrue(content.contains("\"schemaVersion\": 1"))
        assertTrue(content.contains("\"roadmapVersion\": 1"))
        assertTrue(content.contains("\"sourceWorksheet\": \"DSA Sheet Final\""))

        val idMatches = Regex("\"problemId\":\\s*(\\d+)").findAll(content).map { it.groupValues[1].toLong() }.toList()
        val orderMatches = Regex("\"orderIndex\":\\s*(\\d+)").findAll(content).map { it.groupValues[1].toInt() }.toList()
        val serialMatches = Regex("\"serialNo\":\\s*(\\d+)").findAll(content).map { it.groupValues[1].toInt() }.toList()
        val nullUrlCount = Regex("\"problemUrl\":\\s*null").findAll(content).count()
        val nonNullUrlMatches = Regex("\"problemUrl\":\\s*\"([^\"]+)\"").findAll(content).map { it.groupValues[1] }.toList()
        val platformMatches = Regex("\"platform\":\\s*\"([^\"]+)\"").findAll(content).map { it.groupValues[1] }.toList()

        assertEquals(502, idMatches.size)
        assertEquals(502, idMatches.toSet().size)
        assertEquals((1..502).toList(), orderMatches)
        assertEquals((1..502).toList(), serialMatches)
        assertEquals(11, nullUrlCount)
        assertEquals(491, nonNullUrlMatches.size)
        assertEquals(502, platformMatches.size)

        // Verify every non-null URL passes Kotlin PlatformIdentifier.isValidHttpUrl and resolves to a valid platform
        val kotlinPlatformCounts = mutableMapOf<String, Int>()
        for (url in nonNullUrlMatches) {
            assertTrue("Invalid URL in JSON: $url", PlatformIdentifier.isValidHttpUrl(url))
            val identified = PlatformIdentifier.identifyFromUrl(url)
            kotlinPlatformCounts[identified] = (kotlinPlatformCounts[identified] ?: 0) + 1
        }
        kotlinPlatformCounts[PlatformIdentifier.PLATFORM_UNKNOWN] = nullUrlCount

        assertEquals(341, kotlinPlatformCounts[PlatformIdentifier.PLATFORM_LEETCODE])
        assertEquals(147, kotlinPlatformCounts[PlatformIdentifier.PLATFORM_GEEKSFORGEEKS])
        assertEquals(1, kotlinPlatformCounts[PlatformIdentifier.PLATFORM_CSES])
        assertEquals(1, kotlinPlatformCounts[PlatformIdentifier.PLATFORM_HACKERRANK])
        assertEquals(1, kotlinPlatformCounts[PlatformIdentifier.PLATFORM_NAUKRI])
        assertEquals(11, kotlinPlatformCounts[PlatformIdentifier.PLATFORM_UNKNOWN])
        assertEquals(null, kotlinPlatformCounts[PlatformIdentifier.PLATFORM_OTHER])
    }
}
