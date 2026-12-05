package org.osb.scanner.core

/**
 * How much of an app the scanner could actually read.
 *
 * "No match" means little unless the coverage is [COMPLETE]: a [PARTIAL] scan skipped some
 * DEX files, [NO_CODE] means no DEX file was found, and [FAILED] means nothing could be read.
 */
enum class Coverage(val wire: String) {
    COMPLETE("complete"),
    PARTIAL("partial"),
    NO_CODE("no_code"),
    FAILED("failed");

    companion object {
        fun of(dexFilesScanned: Int, hasWarnings: Boolean, error: String?): Coverage = when {
            error != null -> FAILED
            dexFilesScanned == 0 -> NO_CODE
            hasWarnings -> PARTIAL
            else -> COMPLETE
        }
    }
}
