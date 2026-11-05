package org.osb.scanner.core

/** How many scanned apps show a possible dependency on one category. */
data class IndexEntry(val categoryId: String, val appCount: Int)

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
}
