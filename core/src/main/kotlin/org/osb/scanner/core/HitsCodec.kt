package org.osb.scanner.core

/**
 * Compact text form of a list of [CategoryCount], used for local storage.
 * Format: `id:defined:referencedOnly;id:defined:referencedOnly`. Malformed parts are dropped.
 */
object HitsCodec {

    fun encode(counts: List<CategoryCount>): String =
        counts.joinToString(";") { "${it.categoryId}:${it.definedClasses}:${it.referencedOnlyTypes}" }

    fun decode(text: String): List<CategoryCount> {
        if (text.isBlank()) return emptyList()
        return text.split(';').mapNotNull { part ->
            val fields = part.split(':')
            if (fields.size != 3 || fields[0].isEmpty()) return@mapNotNull null
            val defined = fields[1].toIntOrNull() ?: return@mapNotNull null
            val referenced = fields[2].toIntOrNull() ?: return@mapNotNull null
            CategoryCount(fields[0], defined, referenced)
        }
    }
}
