package org.osb.scanner.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportTest {

    private val push = CategoryCount("push", 12, 0)
    private val maps = CategoryCount("maps", 0, 3)
    private val billing = CategoryCount("billing", 4, 1)

    private val apps = listOf(
        AppReport("org.zeta.app", "Zeta \"quoted\"", listOf(push, maps), null),
        AppReport("com.alpha.app", "ألفا", listOf(push), null),
        AppReport("com.plain.app", "Plain", emptyList(), null),
        AppReport("com.broken.app", "Broken", emptyList(), "bad zip"),
    )

    @Test
    fun hitsCodecRoundTrips() {
        val list = listOf(push, maps, billing)
        assertEquals(list, HitsCodec.decode(HitsCodec.encode(list)))
        assertEquals("", HitsCodec.encode(emptyList()))
        assertEquals(emptyList<CategoryCount>(), HitsCodec.decode(""))
    }

    @Test
    fun hitsCodecDropsMalformedParts() {
        assertEquals(
            listOf(push),
            HitsCodec.decode("push:12:0;garbage;maps:x:1;:1:1;billing:1:2:3"),
        )
    }

    @Test
    fun dependencyIndexCountsAppsAndSortsByCount() {
        val index = DependencyIndex.compute(listOf(listOf(push, maps), listOf(push), emptyList(), listOf(billing)))
        assertEquals(
            listOf(IndexEntry("push", 2), IndexEntry("maps", 1), IndexEntry("billing", 1)),
            index,
        )
    }

    @Test
    fun aggregateReportHasNoAppNames() {
        val json = ReportBuilder.build(apps, "0.1.0-alpha", "2026-11-01", includeApps = false)

        assertFalse(json, json.contains("com.alpha.app"))
        assertFalse(json, json.contains("Zeta"))
        assertFalse(json, json.contains("\"apps\""))
        assertTrue(json, json.contains("\"appsScanned\": 3"))
        assertTrue(json, json.contains("\"appsFailed\": 1"))
        assertTrue(json, json.contains("\"appsWithPossibleDependency\": 2"))
        assertTrue(json, json.contains("{\"id\": \"push\", \"appCount\": 2}"))
        assertTrue(json, json.contains("{\"id\": \"maps\", \"appCount\": 1}"))
        assertTrue(json, json.contains("\"catalogVersion\": 1"))
        assertTrue(json, json.trimEnd().endsWith("}"))
    }

    @Test
    fun detailedReportIncludesAppsSortedByPackageAndEscaped() {
        val json = ReportBuilder.build(apps, "0.1.0-alpha", "2026-11-01", includeApps = true)

        assertTrue(json, json.contains("\"apps\""))
        assertTrue(json, json.indexOf("com.alpha.app") < json.indexOf("org.zeta.app"))
        assertTrue(json, json.contains("\"label\": \"Zeta \\\"quoted\\\"\""))
        assertTrue(json, json.contains("ألفا")) // non-ASCII kept as is
        assertTrue(json, json.contains("\"error\": \"bad zip\""))
        assertTrue(json, json.contains("{\"id\": \"maps\", \"definedClasses\": 0, \"referencedOnlyTypes\": 3}"))
    }

    @Test
    fun emptyReportIsStillWellFormed() {
        val json = ReportBuilder.build(emptyList(), "0.1.0-alpha", "2026-11-01", includeApps = true)
        assertTrue(json, json.contains("\"categories\": []"))
        assertTrue(json, json.contains("\"apps\": []"))
        assertEquals(json.count { it == '{' }, json.count { it == '}' })
        assertEquals(json.count { it == '[' }, json.count { it == ']' })
    }

    @Test
    fun quoteEscapesControlCharacters() {
        assertEquals("\"a\\\\b\\n\\t\\u0001\"", ReportBuilder.quote("a\\b\n\t\u0001"))
    }
}
