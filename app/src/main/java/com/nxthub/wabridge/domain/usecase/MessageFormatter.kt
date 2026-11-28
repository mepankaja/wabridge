package com.nxthub.wabridge.domain.usecase

object MessageFormatter {
    private val VARIABLE = Regex("\\{(name|phone|group)\\}", RegexOption.IGNORE_CASE)

    val SUPPORTED_VARIABLES = listOf("{name}", "{phone}", "{group}")

    /** Replaces {name}, {phone} and {group} individually for one recipient. */
    fun personalize(template: String, name: String, phone: String, group: String): String =
        VARIABLE.replace(template) { match ->
            when (match.groupValues[1].lowercase()) {
                "name" -> name
                "phone" -> phone
                else -> group
            }
        }
}
