package org.osb.scanner.core

/** How many scanned apps show a possible dependency on one category. */
data class IndexEntry(val categoryId: String, val appCount: Int)

/** Two categories that appear together in [appCount] apps. [first] comes before [second] in catalog order. */
data class PairEntry(val first: String, val second: String, val appCount: Int)

object DependencyIndex {

    /**
     * @param apps one list of counts per scanned app (apps that failed to scan are left out by the caller).
     * @return categories with at least one app, most common first; ties keep catalog order.
     */
    fun compute(
        apps: List<List<CategoryCount>>,
        catalog: GmsCatalog = GmsCatalog.default,
    ): List<IndexEntry> =
        catalog.categories
            .mapNotNull { c ->
                val n = apps.count { counts -> counts.any { it.categoryId == c.id } }
                if (n == 0) null else IndexEntry(c.id, n)
            }
            .sortedByDescending { it.appCount }

    /**
     * How often two categories appear in the same app. Only pairs seen at least once are returned,
     * most common first; ties keep catalog order. Says nothing about which apps they were.
     */
    fun pairs(
        apps: List<List<CategoryCount>>,
        catalog: GmsCatalog = GmsCatalog.default,
    ): List<PairEntry> {
        val order = catalog.categories.withIndex().associate { it.value.id to it.index }
        val counts = HashMap<Pair<String, String>, Int>()
        for (app in apps) {
            val ids = app.map { it.categoryId }.distinct().filter { it in order }.sortedBy { order.getValue(it) }
            for (i in ids.indices) {
                for (j in i + 1 until ids.size) counts.merge(ids[i] to ids[j], 1, Int::plus)
            }
        }
        return counts.map { (pair, n) -> PairEntry(pair.first, pair.second, n) }
            .sortedWith(
                compareByDescending<PairEntry> { it.appCount }
                    .thenBy { order.getValue(it.first) }
                    .thenBy { order.getValue(it.second) },
            )
    }

    /** Apps that have at least one category and nothing but the catalog's generic ones. */
    fun countOnlyGeneric(
        apps: List<List<CategoryCount>>,
        catalog: GmsCatalog = GmsCatalog.default,
    ): Int = apps.count { counts ->
        counts.isNotEmpty() && counts.all { it.categoryId in catalog.genericCategoryIds }
    }
}
