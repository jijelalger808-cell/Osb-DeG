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

    private val core = CategoryCount("gms_core", 5, 0)
    private val firebaseOther = CategoryCount("firebase_other", 2, 0)

    @Test
    fun pairsCountCooccurrenceInCatalogOrder() {
        val apps = listOf(
            listOf(core, push, maps), // order inside an app must not matter
            listOf(push, core, push), // duplicates inside an app count once
            listOf(maps),
            emptyList(),
            listOf(CategoryCount("not_in_catalog", 1, 0), push),
        )
        assertEquals(
            listOf(
                PairEntry("push", "gms_core", 2),
                PairEntry("push", "maps", 1),
                PairEntry("maps", "gms_core", 1),
            ),
            DependencyIndex.pairs(apps),
        )
    }

    @Test
    fun equalPairCountsAreOrderedByFirstThenSecondCategory() {
        val signIn = CategoryCount("sign_in", 1, 0)
        // Both pairs occur once. (push, gms_core) must come first because push precedes sign_in,
        // even though gms_core comes after maps.
        val apps = listOf(listOf(signIn, maps), listOf(push, core))
        assertEquals(
            listOf(PairEntry("push", "gms_core", 1), PairEntry("sign_in", "maps", 1)),
            DependencyIndex.pairs(apps),
        )
    }

    @Test
    fun equalPairCountsWithTheSameFirstCategoryAreOrderedBySecond() {
        // One app per partner of "push", fed in reverse catalog order on purpose.
        val partners = listOf("gms_core", "billing", "analytics", "ads", "maps")
        val apps = partners.map { listOf(push, CategoryCount(it, 1, 0)) }
        assertEquals(
            listOf("maps", "ads", "analytics", "billing", "gms_core"),
            DependencyIndex.pairs(apps).map { it.second },
        )
    }

    @Test
    fun onlyGenericCountsAppsWithNothingButGenericCategories() {
        val apps = listOf(
            listOf(core),
            listOf(core, firebaseOther),
            listOf(core, push),
            emptyList(),
            listOf(firebaseOther),
        )
        assertEquals(3, DependencyIndex.countOnlyGeneric(apps))
        assertEquals(0, DependencyIndex.countOnlyGeneric(emptyList()))
    }

    @Test
    fun reportCarriesNoiseAndPairFieldsWithoutNames() {
        val list = listOf(
            AppReport("com.secret.one", "One", listOf(core), null),
            AppReport("com.secret.two", "Two", listOf(push, core), null),
            AppReport("com.secret.three", "Three", listOf(firebaseOther, core), null),
            AppReport("com.secret.bad", "Bad", listOf(core), "bad zip"), // failed scans are left out
        )
        val json = ReportBuilder.build(list, "0.1.0-alpha", "2026-11-01", includeApps = false, minPairCount = 1)

        assertTrue(json, json.contains("\"formatVersion\": 3"))
        assertTrue(json, json.contains("\"genericCategories\": [\"firebase_other\", \"gms_core\"]"))
        assertTrue(json, json.contains("\"appsWithOnlyGenericCategories\": 2"))
        assertTrue(json, json.contains("{\"a\": \"push\", \"b\": \"gms_core\", \"appCount\": 1}"))
        assertTrue(json, json.contains("{\"a\": \"firebase_other\", \"b\": \"gms_core\", \"appCount\": 1}"))
        assertFalse(json, json.contains("secret"))
        assertFalse(json, json.contains("\"apps\""))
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
        assertTrue(json, json.contains("\"catalogVersion\": 2"))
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
        assertTrue(json, json.contains("\"categoryPairs\": []"))
        assertTrue(json, json.contains("\"appsWithOnlyGenericCategories\": 0"))
        assertTrue(json, json.contains("\"apps\": []"))
        assertEquals(json.count { it == '{' }, json.count { it == '}' })
        assertEquals(json.count { it == '[' }, json.count { it == ']' })
    }

    @Test
    fun quoteEscapesControlCharacters() {
        assertEquals("\"a\\\\b\\n\\t\\u0001\"", ReportBuilder.quote("a\\b\n\t\u0001"))
    }

    @Test
    fun reportSeparatesCoverageStatesAndUserFromSystemApps() {
        val list = listOf(
            AppReport("a.full", "Full", listOf(push), null, Coverage.COMPLETE, isSystem = false),
            AppReport("b.part", "Part", emptyList(), null, Coverage.PARTIAL, isSystem = false),
            AppReport("c.nocode", "NoCode", emptyList(), null, Coverage.NO_CODE, isSystem = true),
            AppReport("d.bad", "Bad", emptyList(), "bad zip", Coverage.FAILED, isSystem = true),
        )
        val json = ReportBuilder.build(list, "0.1.0-alpha", "2026-11-01", includeApps = false)

        assertTrue(json, json.contains("\"appsScanned\": 3"))
        assertTrue(json, json.contains("\"appsFailed\": 1"))
        assertTrue(json, json.contains("\"appsComplete\": 1"))
        assertTrue(json, json.contains("\"appsPartial\": 1"))
        assertTrue(json, json.contains("\"appsNoCode\": 1"))
        assertTrue(json, json.contains("\"appsUser\": 2"))
        assertTrue(json, json.contains("\"appsSystem\": 2"))
        assertFalse(json, json.contains("a.full"))
    }

    @Test
    fun rarePairsAreLeftOutByDefault() {
        val list = listOf(
            AppReport("p.one", "One", listOf(push, maps), null),
            AppReport("p.two", "Two", listOf(push, maps), null),
            AppReport("p.three", "Three", listOf(push, maps), null),
            AppReport("p.four", "Four", listOf(push, billing), null), // pair seen once
        )
        val json = ReportBuilder.build(list, "0.1.0-alpha", "2026-11-01", includeApps = false)

        assertTrue(json, json.contains("\"pairsMinAppCount\": 3"))
        assertTrue(json, json.contains("{\"a\": \"push\", \"b\": \"maps\", \"appCount\": 3}"))
        assertFalse(json, json.contains("\"b\": \"billing\""))
    }

    @Test
    fun detailedReportCarriesCoverageAndSystemFlag() {
        val list = listOf(AppReport("x.part", "Part", listOf(push), null, Coverage.PARTIAL, isSystem = true))
        val json = ReportBuilder.build(list, "0.1.0-alpha", "2026-11-01", includeApps = true)

        assertTrue(json, json.contains("\"system\": true, \"coverage\": \"partial\""))
    }

    @Test
    fun coverageIsDerivedFromScanFacts() {
        assertEquals(Coverage.COMPLETE, Coverage.of(2, false, null))
        assertEquals(Coverage.PARTIAL, Coverage.of(2, true, null))
        assertEquals(Coverage.NO_CODE, Coverage.of(0, false, null))
        assertEquals(Coverage.FAILED, Coverage.of(0, true, "bad zip"))
        assertEquals(Coverage.FAILED, Coverage.of(3, false, "x"))
    }
}
