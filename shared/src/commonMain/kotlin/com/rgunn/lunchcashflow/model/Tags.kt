package com.rgunn.lunchcashflow.model

/**
 * Tags are stored as a comma-separated string in the database (`tags_csv`).
 *
 * Convention:
 * - store normalized lowercase tokens
 * - allow users to type with or without leading '#'
 */
object Tags {
    fun parse(input: String?): List<String> {
        val raw = input?.trim().orEmpty()
        if (raw.isBlank()) return emptyList()

        // Accept comma-separated primarily, but also tolerate whitespace.
        val parts = raw
            .replace('\n', ',')
            .replace('\t', ',')
            .split(',', ' ')
            .map { it.trim() }
            .filter { it.isNotBlank() }

        return parts
            .map { it.removePrefix("#") }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { it.lowercase() }
            .distinct()
    }

    fun toCsv(tags: List<String>): String? {
        val normalized = tags
            .map { it.trim().removePrefix("#").lowercase() }
            .filter { it.isNotBlank() }
            .distinct()

        return normalized.joinToString(",").ifBlank { null }
    }

    fun toDisplay(tags: List<String>): String {
        return tags.joinToString(", ") { "#${it.trim().removePrefix("#")}" }
    }
}
