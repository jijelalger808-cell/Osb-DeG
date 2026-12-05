package org.osb.scanner.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkScannerTest {

    private val dir: File = Files.createTempDirectory("osb-scanner-test").toFile().also { it.deleteOnExit() }

    private fun zip(name: String, entries: Map<String, ByteArray>): File {
        val f = File(dir, name).also { it.deleteOnExit() }
        ZipOutputStream(f.outputStream()).use { z ->
            for ((entryName, bytes) in entries) {
                z.putNextEntry(ZipEntry(entryName))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return f
    }

    private fun counts(o: ScanOutcome) = o.counts.associateBy { it.categoryId }

    @Test
    fun mergesAcrossDexFilesAndIgnoresNestedOnes() {
        val dex1 = DexBuilder().apply {
            type("Lcom/example/App;", defined = true)
            type("Lcom/google/firebase/messaging/FirebaseMessagingService;", defined = true)
            type("Lcom/google/firebase/messaging/RemoteMessage;") // defined in classes2.dex
            type("Lcom/google/android/gms/maps/GoogleMap;") // never defined
            type("Lcom/google/android/gms/maps/MapView;") // never defined
        }.build()
        val dex2 = DexBuilder().apply {
            type("Lcom/google/firebase/messaging/RemoteMessage;", defined = true)
            type("Lcom/android/billingclient/api/BillingClient;", defined = true)
        }.build()
        val nestedDecoy = DexBuilder().apply {
            type("Lcom/google/android/gms/ads/AdView;", defined = true)
        }.build()

        val apk = zip(
            "app.apk",
            mapOf(
                "classes.dex" to dex1,
                "classes2.dex" to dex2,
                "assets/classes3.dex" to nestedDecoy, // not top-level: must be ignored
                "lib/arm64-v8a/classes.dex" to nestedDecoy,
                "resources.arsc" to ByteArray(4),
            ),
        )

        val outcome = ApkScanner.scan(listOf(apk))

        assertEquals(2, outcome.dexFilesScanned)
        assertNull(outcome.error)
        assertTrue(outcome.warnings.isEmpty())
        val c = counts(outcome)
        assertEquals(CategoryCount("push", 2, 0), c["push"])
        assertEquals(CategoryCount("maps", 0, 2), c["maps"])
        assertEquals(CategoryCount("billing", 1, 0), c["billing"])
        assertNull(c["ads"])
        assertEquals(3, outcome.counts.size)
    }

    @Test
    fun resultsFollowCatalogOrder() {
        val dex = DexBuilder().apply {
            type("Lcom/google/android/gms/tasks/Task;", defined = true) // gms_core: last in catalog
            type("Lcom/google/firebase/messaging/X;", defined = true) // push: first in catalog
        }.build()
        val outcome = ApkScanner.scan(listOf(zip("order.apk", mapOf("classes.dex" to dex))))
        assertEquals(listOf("push", "gms_core"), outcome.counts.map { it.categoryId })
    }

    @Test
    fun splitApksAreMergedToo() {
        val base = DexBuilder().apply {
            type("Lcom/google/android/gms/location/FusedLocationProviderClient;") // referenced in base
        }.build()
        val split = DexBuilder().apply {
            type("Lcom/google/android/gms/location/FusedLocationProviderClient;", defined = true)
        }.build()
        val outcome = ApkScanner.scan(
            listOf(
                zip("base.apk", mapOf("classes.dex" to base)),
                zip("split_feature.apk", mapOf("classes.dex" to split)),
            ),
        )
        assertEquals(2, outcome.dexFilesScanned)
        assertEquals(CategoryCount("location", 1, 0), counts(outcome)["location"])
    }

    @Test
    fun corruptDexIsReportedButOtherDexFilesStillCount() {
        val good = DexBuilder().apply {
            type("Lcom/google/android/gms/location/LocationServices;", defined = true)
        }.build()
        val apk = zip("mixed.apk", mapOf("classes.dex" to good, "classes2.dex" to ByteArray(200) { 7 }))

        val outcome = ApkScanner.scan(listOf(apk))

        assertEquals(1, outcome.dexFilesScanned)
        assertNull(outcome.error) // something was read, so this is not a failure
        assertEquals(1, outcome.warnings.size)
        assertTrue(outcome.warnings[0], outcome.warnings[0].contains("classes2.dex"))
        assertEquals(CategoryCount("location", 1, 0), counts(outcome)["location"])
    }

    @Test
    fun allDexCorruptGivesError() {
        val apk = zip("bad.apk", mapOf("classes.dex" to ByteArray(300)))
        val outcome = ApkScanner.scan(listOf(apk))
        assertEquals(0, outcome.dexFilesScanned)
        assertNotNull(outcome.error)
    }

    @Test
    fun notAZipGivesError() {
        val f = File(dir, "plain.txt").also { it.writeText("this is not a zip"); it.deleteOnExit() }
        val outcome = ApkScanner.scan(listOf(f))
        assertNotNull(outcome.error)
        assertTrue(outcome.counts.isEmpty())
    }

    @Test
    fun missingFileGivesError() {
        val outcome = ApkScanner.scan(listOf(File(dir, "does-not-exist.apk")))
        assertNotNull(outcome.error)
    }

    @Test
    fun noApkPathsGivesError() {
        assertNotNull(ApkScanner.scan(emptyList()).error)
    }

    @Test
    fun apkWithoutCodeIsNotAnError() {
        val outcome = ApkScanner.scan(listOf(zip("nocode.apk", mapOf("resources.arsc" to ByteArray(4)))))
        assertEquals(0, outcome.dexFilesScanned)
        assertNull(outcome.error)
        assertTrue(outcome.counts.isEmpty())
    }

    @Test
    fun oversizedDexIsSkippedWithAWarning() {
        val small = DexBuilder().apply {
            type("Lcom/google/android/gms/location/LocationServices;", defined = true)
        }.build()
        val big = DexBuilder().apply {
            for (i in 0 until 200) type("Lcom/google/android/gms/maps/Generated$i;", defined = true)
        }.build()
        assertTrue(big.size > small.size)

        val apk = zip("limit.apk", mapOf("classes.dex" to small, "classes2.dex" to big))
        val outcome = ApkScanner.scan(listOf(apk), maxDexBytes = small.size)

        assertEquals(1, outcome.dexFilesScanned)
        assertNull(outcome.error)
        assertEquals(1, outcome.warnings.size)
        assertTrue(outcome.warnings[0], outcome.warnings[0].contains("classes2.dex"))
        assertNull(counts(outcome)["maps"])
        assertEquals(CategoryCount("location", 1, 0), counts(outcome)["location"])
    }

    @Test
    fun customCatalogIsUsed() {
        val catalog = GmsCatalog(7, listOf(Category("x", "X", "إكس", listOf("Lcom/example/"))))
        val dex = DexBuilder().apply {
            type("Lcom/example/App;", defined = true)
            type("Lcom/google/firebase/messaging/X;", defined = true)
        }.build()
        val outcome = ApkScanner.scan(listOf(zip("custom.apk", mapOf("classes.dex" to dex))), catalog)
        assertEquals(listOf(CategoryCount("x", 1, 0)), outcome.counts)
    }

    @Test
    fun cleanScanIsComplete() {
        val dex = DexBuilder().apply { type("Lcom/google/android/gms/maps/GoogleMap;") }.build()
        val out = ApkScanner.scan(listOf(zip("ok.apk", mapOf("classes.dex" to dex))))
        assertEquals(Coverage.COMPLETE, out.coverage)
    }

    @Test
    fun skippedDexMakesTheScanPartialNotComplete() {
        val small = DexBuilder().apply { type("Lcom/google/android/gms/maps/GoogleMap;") }.build()
        val big = DexBuilder().apply {
            for (i in 0 until 40) type("Lcom/example/Filler$i;", defined = true)
        }.build()
        assertTrue(big.size > small.size)

        val out = ApkScanner.scan(
            listOf(zip("part.apk", mapOf("classes.dex" to small, "classes2.dex" to big))),
            maxDexBytes = small.size,
        )
        assertEquals(1, out.dexFilesScanned)
        assertEquals(1, out.warnings.size)
        assertNull(out.error)
        assertEquals(Coverage.PARTIAL, out.coverage)
    }

    @Test
    fun noCodeAndFailureAreDistinguished() {
        val noCode = ApkScanner.scan(listOf(zip("res.apk", mapOf("res/raw/x.bin" to ByteArray(4)))))
        assertEquals(Coverage.NO_CODE, noCode.coverage)

        val corrupt = ApkScanner.scan(listOf(zip("bad.apk", mapOf("classes.dex" to ByteArray(200)))))
        assertEquals(Coverage.FAILED, corrupt.coverage)
    }

    @Test
    fun unsupportedDexVersionIsReportedNotSilentlyRead() {
        val dex = DexBuilder().apply { type("Lcom/google/android/gms/maps/GoogleMap;") }.build()
        "099".toByteArray(Charsets.ISO_8859_1).copyInto(dex, 4)
        val out = ApkScanner.scan(listOf(zip("v.apk", mapOf("classes.dex" to dex))))
        assertEquals(Coverage.FAILED, out.coverage)
        assertTrue(out.error!!, out.error!!.contains("unsupported DEX version"))
    }

    @Test
    fun pairipClassesShowUpAsPlayLicenseTrace() {
        val dex = DexBuilder().apply {
            type("Lcom/pairip/licensecheck/LicenseClient;", defined = true)
            type("Lcom/android/vending/licensing/ILicensingService;")
        }.build()
        val out = ApkScanner.scan(listOf(zip("p.apk", mapOf("classes.dex" to dex))))
        val c = counts(out).getValue("play_license")
        assertEquals(1, c.definedClasses)
        assertEquals(1, c.referencedOnlyTypes)
    }
}
