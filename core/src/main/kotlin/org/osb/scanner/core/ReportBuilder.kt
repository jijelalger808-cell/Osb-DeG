package org.osb.scanner.core

/** One app as it appears in an exported report. */
data class AppReport(
    val packageName: String,
    val label: String,
    val counts: List<CategoryCount>,
    val error: String?,
)

/**
 * Builds the JSON report the user can export by hand.
 *
 * By default only aggregate numbers are written. Package names and labels are
 * included only when [includeApps] is true, because the list of installed apps is sensitive.
 * No device model, OS version or device identifier is ever written.
 */
object ReportBuilder {

    const val NOTE =
        "Possible dependency, not a diagnosis. A Google library class inside an app does not " +
            "mean the app fails without it. Counts are classes defined inside the app or types " +
            "it references without defining."

    fun build(
        apps: List<AppReport>,
        toolVersion: String,
        date: String,
        includeApps: Boolean,
        catalog: GmsCatalog = GmsCatalog.default,
    ): String {
        val ok = apps.filter { it.error == null }
        val index = DependencyIndex.compute(ok.map { it.counts }, catalog)
        val withDeps = ok.count { it.counts.isNotEmpty() }

        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"format\": \"osb-scanner-report\",\n")
        sb.append("  \"formatVersion\": 2,\n")
        sb.append("  \"toolVersion\": ").append(quote(toolVersion)).append(",\n")
        sb.append("  \"catalogVersion\": ").append(catalog.version).append(",\n")
        sb.append("  \"date\": ").append(quote(date)).append(",\n")
        sb.append("  \"note\": ").append(quote(NOTE)).append(",\n")
        sb.append("  \"appsScanned\": ").append(ok.size).append(",\n")
        sb.append("  \"appsFailed\": ").append(apps.size - ok.size).append(",\n")
        sb.append("  \"appsWithPossibleDependency\": ").append(withDeps).append(",\n")

        val countsPerApp = ok.map { it.counts }
        sb.append("  \"genericCategories\": [")
            .append(catalog.genericCategoryIds.sorted().joinToString(", ") { quote(it) })
            .append("],\n")
        sb.append("  \"appsWithOnlyGenericCategories\": ")
            .append(DependencyIndex.countOnlyGeneric(countsPerApp, catalog)).append(",\n")

        sb.append("  \"categoryPairs\": ")
        appendArray(
            sb,
            DependencyIndex.pairs(countsPerApp, catalog).map {
                "{\"a\": ${quote(it.first)}, \"b\": ${quote(it.second)}, \"appCount\": ${it.appCount}}"
            },
            indent = "    ",
            closing = "  ]",
        )
        sb.append(",\n")

        sb.append("  \"categories\": ")
        appendArray(
            sb,
            index.map { "{\"id\": ${quote(it.categoryId)}, \"appCount\": ${it.appCount}}" },
            indent = "    ",
            closing = "  ]",
        )

        if (includeApps) {
            sb.append(",\n  \"apps\": ")
            val rows = apps.sortedBy { it.packageName }.map { app ->
                val cats = app.counts.joinToString(", ") {
                    "{\"id\": ${quote(it.categoryId)}, \"definedClasses\": ${it.definedClasses}, " +
                        "\"referencedOnlyTypes\": ${it.referencedOnlyTypes}}"
                }
                val err = if (app.error != null) ", \"error\": ${quote(app.error)}" else ""
                "{\"package\": ${quote(app.packageName)}, \"label\": ${quote(app.label)}, " +
                    "\"categories\": [$cats]$err}"
            }
            appendArray(sb, rows, indent = "    ", closing = "  ]")
        }

        sb.append("\n}\n")
        return sb.toString()
    }

    private fun appendArray(sb: StringBuilder, items: List<String>, indent: String, closing: String) {
        if (items.isEmpty()) {
            sb.append("[]")
            return
        }
        sb.append("[\n")
        items.forEachIndexed { i, item ->
            sb.append(indent).append(item)
            if (i < items.lastIndex) sb.append(',')
            sb.append('\n')
        }
        sb.append(closing)
    }

    /** JSON string literal. Non-ASCII text is kept as is; control characters are escaped. */
    fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (ch in s) {
            when {
                ch == '"' -> sb.append("\\\"")
                ch == '\\' -> sb.append("\\\\")
                ch == '\n' -> sb.append("\\n")
                ch == '\r' -> sb.append("\\r")
                ch == '\t' -> sb.append("\\t")
                ch < ' ' -> sb.append(String.format("\\u%04x", ch.code))
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }
}
