package com.nxthub.wabridge.utils

import com.nxthub.wabridge.data.database.entities.Contact
import com.nxthub.wabridge.domain.model.ParsedPhone

object PhoneUtils {

    /**
     * Builds an international number from a country code and a number typed by the user.
     * - "+..." or "00..." numbers are treated as already international.
     * - Otherwise the number is national: leading zeros are removed and the country code is prepended.
     * - A number that is 11+ digits and already starts with the country code is treated as international.
     * Returns null when the result is not a plausible phone number (8 to 15 digits, ITU-T E.164).
     */
    fun parse(countryCodeRaw: String, mobileRaw: String): ParsedPhone? {
        val cc = countryCodeRaw.filter { it.isDigit() }
        val trimmed = mobileRaw.trim()
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return null

        val full: String
        val national: String
        val usedCc: String
        if (trimmed.startsWith("+") || digits.startsWith("00")) {
            val d = if (digits.startsWith("00")) digits.drop(2) else digits
            full = d
            if (cc.isNotEmpty() && d.startsWith(cc)) {
                usedCc = cc
                national = d.drop(cc.length)
            } else {
                usedCc = ""
                national = d
            }
        } else {
            val n = digits.trimStart('0')
            if (cc.isNotEmpty() && n.length >= 11 && n.startsWith(cc)) {
                usedCc = cc
                full = n
                national = n.drop(cc.length)
            } else {
                usedCc = cc
                full = cc + n
                national = n
            }
        }
        if (national.isEmpty() || full.length !in 8..15) return null
        return ParsedPhone(usedCc, national, full)
    }

    /** Human readable number such as "+91 9876543210". */
    fun display(contact: Contact): String =
        if (contact.countryCode.isNotBlank()) "+${contact.countryCode} ${contact.mobile}"
        else "+${contact.whatsappNumber}"

    fun displayFull(fullDigits: String): String = "+$fullDigits"
}
