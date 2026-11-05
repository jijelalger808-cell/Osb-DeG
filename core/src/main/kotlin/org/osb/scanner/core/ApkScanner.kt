package org.osb.scanner.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

/** How many types of one category an app has, split by whether the app defines them. */
data class CategoryCount(
    val categoryId: String,
    val definedClasses: Int,
    val referencedOnlyTypes: Int,
)

/**
 * Result of scanning one app.
 *
 * [error] is set only when nothing could be read at all; [warnings] lists
 * individual files that were skipped.
 */
data class ScanOutcome(
    val dexFilesScanned: Int,
    val counts: List<CategoryCount>,
    val warnings: List<String>,
    val error: String?,
)

object ApkScanner {

    /** Upper bound for a single classes*.dex entry. Real ones are far smaller. */
    const val MAX_DEX_BYTES = 64 * 1024 * 1024

    private val DEX_NAME = Regex("^classes\\d*\\.dex$")

    /**
     * Scans every top-level `classes*.dex` of the given APK files (base APK plus splits)
     * and merges the results: a type defined in any DEX file counts as defined,
     * and "referenced only" means it is defined in none of them.
     */
    fun scan(apks: List<File>, catalog: GmsCatalog = GmsCatalog.default): ScanOutcome {
        if (apks.isEmpty()) return ScanOutcome(0, emptyList(), emptyList(), "no APK file to scan")

        val definedAll = HashSet<String>()
        val referencedAll = HashSet<String>()
        val warnings = ArrayList<String>()
        var dexScanned = 0

        for (apk in apks) {
            try {
                ZipFile(apk).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory || !DEX_NAME.matches(entry.name)) continue
                        try {
                            val bytes = zip.getInputStream(entry).use { readAtMost(it, MAX_DEX_BYTES) }
                            val types = DexTypeReader.read(bytes, catalog::matchesAny)
                            definedAll.addAll(types.defined)
                            referencedAll.addAll(types.referencedOnly)
                            dexScanned++
                        } catch (e: DexFormatException) {
                            warnings += "${apk.name}!${entry.name}: ${e.message}"
                        } catch (e: IOException) {
                            warnings += "${apk.name}!${entry.name}: ${e.message}"
                        }
                    }
                }
            } catch (e: IOException) {
                warnings += "${apk.name}: ${e.message}"
            }
        }

        referencedAll.removeAll(definedAll)

        val definedByCategory = HashMap<String, Int>()
        for (d in definedAll) catalog.classify(d)?.let { definedByCategory.merge(it.id, 1, Int::plus) }
        val referencedByCategory = HashMap<String, Int>()
        for (r in referencedAll) catalog.classify(r)?.let { referencedByCategory.merge(it.id, 1, Int::plus) }

        val counts = catalog.categories.mapNotNull { c ->
            val d = definedByCategory[c.id] ?: 0
            val r = referencedByCategory[c.id] ?: 0
            if (d == 0 && r == 0) null else CategoryCount(c.id, d, r)
        }

        val error = if (dexScanned == 0 && warnings.isNotEmpty()) warnings.joinToString("; ") else null
        return ScanOutcome(dexScanned, counts, warnings, error)
    }

    private fun readAtMost(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream(64 * 1024)
        val chunk = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            total += n
            if (total > limit) throw DexFormatException("DEX entry is larger than $limit bytes")
            out.write(chunk, 0, n)
        }
        return out.toByteArray()
    }
}
