package org.osb.scanner.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DexTypeReaderTest {

    private val catalog = GmsCatalog.default

    private fun read(dex: ByteArray) = DexTypeReader.read(dex, catalog::matchesAny)

    private fun expectFormatError(dex: ByteArray) {
        try {
            read(dex)
            fail("expected DexFormatException")
        } catch (_: DexFormatException) {
            // expected
        }
    }

    @Test
    fun separatesDefinedFromReferencedOnlyAndSkipsUnrelatedTypes() {
        val dex = DexBuilder().apply {
            type("Lcom/example/App;", defined = true)
            type("Landroid/app/Activity;")
            type("Lcom/google/android/material/button/MaterialButton;") // Google, but not a Google *service*
            type("Lcom/google/firebase/messaging/FirebaseMessagingService;", defined = true)
            type("Lcom/google/android/gms/maps/GoogleMap;")
            type("Lcom/android/billingclient/api/BillingClient;", defined = true)
            plainString("Lcom/google/android/gms/tasks/NotATypeJustAString;")
        }.build()

        val types = read(dex)

        assertEquals(
            listOf(
                "Lcom/google/firebase/messaging/FirebaseMessagingService;",
                "Lcom/android/billingclient/api/BillingClient;",
            ),
            types.defined,
        )
        assertEquals(listOf("Lcom/google/android/gms/maps/GoogleMap;"), types.referencedOnly)
    }

    @Test
    fun emptyTablesAreFine() {
        val types = read(DexBuilder().build())
        assertTrue(types.defined.isEmpty())
        assertTrue(types.referencedOnly.isEmpty())
    }

    @Test
    fun filterReceivesRawDescriptorBytes() {
        val dex = DexBuilder().apply {
            type("Lone/Two;", defined = true)
            type("Lthree/Four;")
        }.build()
        val seen = ArrayList<String>()
        val types = DexTypeReader.read(dex) { buf, start, length ->
            val s = String(buf, start, length, Charsets.UTF_8)
            seen += s
            s.startsWith("Lthree/")
        }
        assertEquals(setOf("Lone/Two;", "Lthree/Four;"), seen.toSet())
        assertEquals(listOf("Lthree/Four;"), types.referencedOnly)
        assertTrue(types.defined.isEmpty())
    }

    @Test
    fun longDescriptorsNeedingTwoByteLengthPrefix() {
        val name = "Lcom/google/android/gms/maps/" + "A".repeat(200) + ";"
        val dex = DexBuilder().apply { type(name, defined = true) }.build()
        assertEquals(listOf(name), read(dex).defined)
    }

    @Test
    fun rejectsTooSmallAndWrongMagic() {
        expectFormatError(ByteArray(10))
        val dex = DexBuilder().build()
        expectFormatError(dex.copyOf().also { it[0] = 'x'.code.toByte() })
    }

    @Test
    fun rejectsOtherByteOrder() {
        expectFormatError(DexBuilder.putInt(DexBuilder().build(), 40, 0x78563412))
    }

    @Test
    fun rejectsTablesOutsideTheFile() {
        val dex = DexBuilder().apply { type("Lcom/google/firebase/messaging/X;", defined = true) }.build()
        expectFormatError(DexBuilder.putInt(dex, 68, dex.size)) // type_ids_off at end of file
        expectFormatError(DexBuilder.putInt(dex, 64, 1_000_000)) // huge type count
        expectFormatError(DexBuilder.putInt(dex, 100, dex.size - 4)) // class_defs run past the end
        expectFormatError(DexBuilder.putInt(dex, 60, 4)) // string_ids inside the header
    }

    @Test
    fun rejectsDanglingIndexesAndOffsets() {
        val dex = DexBuilder().apply { type("Lcom/google/firebase/messaging/X;", defined = true) }.build()
        val typeIdsOff = 0x70 + 4 // one string
        val classDefsOff = typeIdsOff + 4
        expectFormatError(DexBuilder.putInt(dex, typeIdsOff, 99)) // type -> missing string
        expectFormatError(DexBuilder.putInt(dex, classDefsOff, 99)) // class_def -> missing type
        expectFormatError(DexBuilder.putInt(dex, 0x70, dex.size + 10)) // string data offset past EOF
    }

    @Test
    fun rejectsUnterminatedString() {
        val dex = DexBuilder().apply { type("Lcom/google/firebase/messaging/X;") }.build()
        val broken = dex.copyOf().also { it[it.size - 1] = 'Z'.code.toByte() } // overwrite final NUL
        expectFormatError(broken)
    }

    private fun sample(version: String = "035", containerExtra: Int = 0) = DexBuilder().apply {
        type("Lcom/example/App;", defined = true)
        type("Lcom/google/android/gms/maps/GoogleMap;")
    }.build(version, containerExtra)

    private fun withVersionBytes(dex: ByteArray, version: String): ByteArray =
        dex.copyOf().also { version.toByteArray(Charsets.ISO_8859_1).copyInto(it, 4) }

    @Test
    fun acceptsDocumentedVersions() {
        for (v in listOf("035", "037", "038", "039", "040")) {
            val types = read(withVersionBytes(sample(), v))
            assertEquals(v, listOf("Lcom/google/android/gms/maps/GoogleMap;"), types.referencedOnly)
        }
    }

    @Test
    fun rejectsUnknownOrMalformedVersions() {
        for (v in listOf("099", "034", "042", "000", "abc")) expectFormatError(withVersionBytes(sample(), v))
        // The byte after the three digits must be NUL.
        expectFormatError(sample().copyOf().also { it[7] = 'x'.code.toByte() })
    }

    @Test
    fun readsASingleLogicalDexContainer() {
        val types = read(sample("041"))
        assertEquals(listOf("Lcom/google/android/gms/maps/GoogleMap;"), types.referencedOnly)
    }

    @Test
    fun rejectsContainerWithSeveralLogicalDexFiles() {
        expectFormatError(sample("041", containerExtra = 64))
    }

    @Test
    fun rejectsContainerWhoseHeaderIsTooShort() {
        // A 035 layout relabelled as 041 has no room for the container fields.
        expectFormatError(withVersionBytes(sample(), "041"))
    }
}
