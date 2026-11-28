package com.nxthub.wabridge.utils

import com.nxthub.wabridge.domain.model.ImportRow

object CsvUtils {

    val HEADER = listOf("name", "phone", "country_code", "email", "notes", "groups")

    /** RFC 4180 style parser. Auto-detects ';' as delimiter when it is more common than ','. */
    fun parse(input: String): List<List<String>> {
        val text = input.removePrefix("\uFEFF")
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val delimiter = if (firstLine.count { it == ';' } > firstLine.count { it == ',' }) ';' else ','

        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    delimiter -> {
                        row.add(field.toString())
                        field.clear()
                    }
                    '\r' -> { /* ignore, handled by \n */ }
                    '\n' -> {
                        row.add(field.toString())
                        field.clear()
                        rows.add(row)
                        row = ArrayList()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    fun toImportRows(rows: List<List<String>>): List<ImportRow> {
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.trim().lowercase().replace(" ", "_") }
        val hasHeader = header.any { it == "name" || it == "full_name" } &&
            header.any { it in PHONE_KEYS }
        val body = if (hasHeader) rows.drop(1) else rows

        fun index(vararg keys: String): Int =
            if (hasHeader) header.indexOfFirst { it in keys } else -1

        val nameIdx = if (hasHeader) index("name", "full_name") else 0
        val phoneIdx = if (hasHeader) index(*PHONE_KEYS.toTypedArray()) else 1
        val ccIdx = index("country_code", "countrycode", "cc")
        val emailIdx = index("email", "e-mail")
        val notesIdx = index("notes", "note")
        val groupsIdx = index("groups", "group")

        fun cell(r: List<String>, idx: Int): String =
            if (idx >= 0 && idx < r.size) unescapeCell(r[idx].trim()) else ""

        return body.map { r ->
            ImportRow(
                name = cell(r, nameIdx),
                phone = cell(r, phoneIdx),
                countryCode = cell(r, ccIdx),
                email = cell(r, emailIdx),
                notes = cell(r, notesIdx),
                groups = cell(r, groupsIdx).split(';', '|').map { it.trim() }.filter { it.isNotEmpty() }
            )
        }
    }

    fun write(rows: List<List<String>>): String = buildString {
        rows.forEach { r -> append(r.joinToString(",") { escape(it) }).append("\r\n") }
    }

    fun escape(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' || it == ';' }
        val v = value.replace("\"", "\"\"")
        return if (needsQuotes) "\"$v\"" else v
    }

    /** Prevents spreadsheet formula injection when a text cell starts with = or @. */
    fun safeText(value: String): String =
        if (value.startsWith("=") || value.startsWith("@")) "'$value" else value

    private fun unescapeCell(value: String): String =
        if (value.length > 1 && value[0] == '\'' && (value[1] == '=' || value[1] == '@')) value.drop(1) else value

    private val PHONE_KEYS = listOf("phone", "mobile", "number", "phone_number", "mobile_number", "whatsapp")
}
