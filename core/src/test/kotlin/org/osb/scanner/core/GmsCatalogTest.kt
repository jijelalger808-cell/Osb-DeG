package org.osb.scanner.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GmsCatalogTest {

    private val catalog = GmsCatalog.default

    private fun idOf(descriptor: String) = catalog.classify(descriptor)?.id

    @Test
    fun mostSpecificPrefixWins() {
        assertEquals("sms_otp", idOf("Lcom/google/android/gms/auth/api/phone/SmsRetriever;"))
        assertEquals("sign_in", idOf("Lcom/google/android/gms/auth/api/signin/GoogleSignIn;"))
        assertEquals("integrity", idOf("Lcom/google/android/play/core/integrity/IntegrityManager;"))
        assertEquals("play_core", idOf("Lcom/google/android/play/core/review/ReviewManager;"))
        assertEquals("push", idOf("Lcom/google/firebase/messaging/FirebaseMessagingService;"))
        assertEquals("firebase_other", idOf("Lcom/google/firebase/firestore/FirebaseFirestore;"))
        assertEquals("gms_core", idOf("Lcom/google/android/gms/tasks/Task;"))
        assertEquals("billing", idOf("Lcom/android/billingclient/api/BillingClient;"))
    }

    @Test
    fun licensingTracesAndInstallReferrerAreNotBilling() {
        assertEquals("play_license", idOf("Lcom/pairip/licensecheck/LicenseClient;"))
        assertEquals("play_license", idOf("Lcom/google/android/vending/licensing/LicenseChecker;"))
        assertEquals("play_license", idOf("Lcom/android/vending/licensing/ILicensingService;"))
        assertEquals("install_referrer", idOf("Lcom/android/installreferrer/api/InstallReferrerClient;"))
        assertEquals("billing", idOf("Lcom/google/android/vending/expansion/downloader/Helpers;"))
        assertTrue(GmsCatalog.default.version >= 2)
    }

    @Test
    fun googleLibrariesThatAreNotServicesAreNotMatched() {
        assertNull(idOf("Lcom/google/android/material/button/MaterialButton;"))
        assertNull(idOf("Lcom/google/gson/Gson;"))
        assertNull(idOf("Lcom/google/common/collect/ImmutableList;"))
        assertNull(idOf("Lcom/example/App;"))
        assertFalse(bytesMatch("Lcom/google/android/material/button/MaterialButton;"))
        assertFalse(bytesMatch("Lcom/google/protobuf/Message;"))
    }

    @Test
    fun byteMatcherAgreesWithStringClassifier() {
        val samples = listOf(
            "Lcom/google/android/gms/maps/GoogleMap;",
            "Lcom/google/firebase/FirebaseApp;",
            "Lcom/android/installreferrer/api/InstallReferrerClient;",
            "Lcom/google/android/material/Foo;",
            "Landroid/os/Bundle;",
            "Lcom/google/android/gms/", // exactly a prefix, no class name
        )
        for (s in samples) {
            assertEquals(s, catalog.classify(s) != null, bytesMatch(s))
        }
    }

    @Test
    fun matcherHonoursStartAndLengthInsideALargerBuffer() {
        val padded = "xxxLcom/google/android/gms/maps/GoogleMap;yyy".toByteArray(Charsets.US_ASCII)
        val descriptorLen = "Lcom/google/android/gms/maps/GoogleMap;".length
        assertTrue(catalog.matchesAny(padded, 3, descriptorLen))
        // A window that cuts the descriptor before the end of the prefix must not match.
        assertFalse(catalog.matchesAny(padded, 3, 10))
    }

    @Test
    fun everyCategoryHasLabelsInBothLanguages() {
        for (c in catalog.categories) {
            assertTrue(c.id, c.labelEn.isNotBlank())
            assertTrue(c.id, c.labelAr.isNotBlank())
            assertEquals(c.labelAr, catalog.label(c.id, "ar"))
            assertEquals(c.labelEn, catalog.label(c.id, "en"))
            assertEquals(c.labelEn, catalog.label(c.id, "fr"))
        }
        assertEquals("unknown_id", catalog.label("unknown_id", "ar"))
        assertNotNull(catalog.category("push"))
    }

    @Test
    fun catalogRejectsAmbiguousDefinitions() {
        try {
            GmsCatalog(
                1,
                listOf(
                    Category("a", "A", "أ", listOf("Lcom/x/")),
                    Category("b", "B", "ب", listOf("Lcom/x/")),
                ),
            )
            fail("expected duplicate prefix to be rejected")
        } catch (_: IllegalArgumentException) {
            // expected
        }
        try {
            Category("bad:id", "A", "أ", listOf("Lcom/x/"))
            fail("expected bad id to be rejected")
        } catch (_: IllegalArgumentException) {
            // expected
        }
        try {
            Category("ok", "A", "أ", listOf("com/x/"))
            fail("expected bad prefix to be rejected")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun genericCategoriesMustExistInTheCatalog() {
        assertEquals(setOf("gms_core", "firebase_other"), catalog.genericCategoryIds)
        try {
            GmsCatalog(1, listOf(Category("a", "A", "أ", listOf("Lcom/x/"))), setOf("nope"))
            fail("expected an unknown generic category to be rejected")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    private fun bytesMatch(descriptor: String): Boolean {
        val b = descriptor.toByteArray(Charsets.US_ASCII)
        return catalog.matchesAny(b, 0, b.size)
    }
}
