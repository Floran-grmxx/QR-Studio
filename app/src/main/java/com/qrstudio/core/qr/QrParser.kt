package com.qrstudio.core.qr

import java.net.URLDecoder

/**
 * Parses standard QR payload strings back into structured values — the inverse
 * of [QrPayload]. Pure JVM (no Android dependency) so it stays unit-testable.
 */
object QrParser {

    data class WifiInfo(
        val ssid: String,
        val password: String,
        val encryption: QrPayload.WifiEncryption,
        val hidden: Boolean,
        /** WPA3 (T:WPA3 or T:SAE): needs a WPA3 passphrase when joining, not a WPA2 one. */
        val wpa3: Boolean = false
    )

    /**
     * Editable form values recovered from a payload. Only the fields relevant
     * to [type] are populated; everything else keeps its empty default.
     */
    data class FormPrefill(
        val type: QrType,
        val urlValue: String = "",
        val textValue: String = "",
        val wifiSsid: String = "",
        val wifiPassword: String = "",
        val wifiEncIndex: Int = 0,
        val wifiHidden: Boolean = false,
        val contactName: String = "",
        val contactOrg: String = "",
        val contactPhone: String = "",
        val contactEmail: String = "",
        val emailTo: String = "",
        val emailSubject: String = "",
        val emailBody: String = "",
        val smsNumber: String = "",
        val smsMessage: String = "",
        val phoneNumber: String = "",
        val geoLat: String = "",
        val geoLng: String = ""
    )

    /**
     * Best-effort recovery of form fields from a payload, or null when the
     * content cannot be edited as a form (embedded files, contacts with extra fields…).
     */
    fun toForm(content: String, type: QrType): FormPrefill? {
        val value = content.trim()
        return when (type) {
            QrType.URL -> FormPrefill(type, urlValue = value)
            QrType.TEXT -> FormPrefill(type, textValue = content)
            QrType.WIFI -> parseWifi(value)?.let {
                FormPrefill(
                    type,
                    wifiSsid = it.ssid,
                    wifiPassword = it.password,
                    wifiEncIndex = it.encryption.ordinal,
                    wifiHidden = it.hidden
                )
            }
            QrType.EMAIL -> parseMailto(matMsgToMailto(value) ?: value)
            QrType.SMS -> parseSms(value)
            QrType.PHONE -> FormPrefill(type, phoneNumber = stripPrefix(value, "tel:").trim())
            QrType.GEO -> parseGeo(value)
            QrType.CONTACT -> parseVCard(meCardToVCard(value) ?: value)
            QrType.FILE -> null
        }
    }

    /** Parses a WIFI:…;; payload, unescaping the backslash-escaped values. */
    fun parseWifi(content: String): WifiInfo? {
        if (!content.startsWith("WIFI:", ignoreCase = true)) return null
        val fields = splitWifiFields(content.substring(5))
        val type = fields["T"] ?: "nopass"
        val ssid = fields["S"] ?: return null
        val password = fields["P"] ?: ""
        val hidden = fields["H"]?.equals("true", ignoreCase = true) == true
        val upperType = type.uppercase()
        val encryption = when (upperType) {
            "WPA", "WPA2", "WPA3", "SAE" -> QrPayload.WifiEncryption.WPA
            "WEP" -> QrPayload.WifiEncryption.WEP
            else -> QrPayload.WifiEncryption.NONE
        }
        return WifiInfo(ssid, password, encryption, hidden, wpa3 = upperType == "WPA3" || upperType == "SAE")
    }

    /**
     * Converts a DoCoMo `MATMSG:TO:…;SUB:…;BODY:…;;` e-mail into a standard mailto: link
     * that mail apps understand. Returns null when [content] is not a MATMSG payload.
     */
    fun matMsgToMailto(content: String): String? {
        val value = content.trim()
        if (!value.startsWith("MATMSG:", ignoreCase = true)) return null
        val fields = splitWifiFields(value.substring("MATMSG:".length))
        return QrPayload.email(
            to = fields["TO"].orEmpty(),
            subject = fields["SUB"].orEmpty(),
            body = fields["BODY"].orEmpty()
        )
    }

    /**
     * Converts a DoCoMo `MECARD:N:Doe,John;TEL:…;EMAIL:…;;` contact into a vCard that the
     * contacts app can import. Returns null when [content] is not a MECARD payload.
     */
    fun meCardToVCard(content: String): String? {
        val value = content.trim()
        if (!value.startsWith("MECARD:", ignoreCase = true)) return null
        val fieldList = splitFieldList(value.substring("MECARD:".length))
        val fields = fieldList.toMap()
        // A business card often lists several numbers or addresses: keep them all.
        val phones = fieldList.filter { it.first == "TEL" }.map { it.second.trim() }.filter(String::isNotEmpty)
        val emails = fieldList.filter { it.first == "EMAIL" }.map { it.second.trim() }.filter(String::isNotEmpty)
        // MECARD names are "Last,First": show them as "First Last".
        val nameParts = fields["N"].orEmpty().split(',').map(String::trim).filter(String::isNotEmpty)
        val fullName = nameParts.reversed().joinToString(" ")
        val card = QrPayload.vCard(
            fullName = fullName,
            organization = fields["ORG"].orEmpty(),
            title = "",
            phone = phones.firstOrNull().orEmpty(),
            email = emails.firstOrNull().orEmpty(),
            url = fields["URL"].orEmpty(),
            address = fields["ADR"].orEmpty(),
            note = fields["NOTE"].orEmpty()
        )
        val extraLines = phones.drop(1).map { "TEL;TYPE=CELL:${oneLine(it)}" } +
            emails.drop(1).map { "EMAIL:${oneLine(it)}" }
        if (extraLines.isEmpty()) return card
        return card.removeSuffix("END:VCARD") + extraLines.joinToString("\n", postfix = "\n") + "END:VCARD"
    }

    /** Values of the extra vCard lines must not inject further lines. */
    private fun oneLine(value: String): String = value.replace("\r", " ").replace("\n", " ")

    private fun splitWifiFields(body: String): Map<String, String> = splitFieldList(body).toMap()

    /** `KEY:value;` fields in order, keys upper-cased; repeated keys are all kept. */
    private fun splitFieldList(body: String): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        val current = StringBuilder()
        val tokens = mutableListOf<String>()
        var i = 0
        while (i < body.length) {
            val c = body[i]
            when {
                c == '\\' && i + 1 < body.length -> {
                    current.append(body[i + 1]); i += 2
                }
                c == ';' -> {
                    tokens.add(current.toString()); current.clear(); i++
                }
                else -> {
                    current.append(c); i++
                }
            }
        }
        if (current.isNotEmpty()) tokens.add(current.toString())
        tokens.forEach { token ->
            val idx = token.indexOf(':')
            if (idx > 0) result.add(token.substring(0, idx).uppercase() to token.substring(idx + 1))
        }
        return result
    }

    private fun parseMailto(value: String): FormPrefill? {
        if (!value.startsWith("mailto:", ignoreCase = true)) return null
        val body = value.substring("mailto:".length)
        val queryStart = body.indexOf('?')
        val rawTo = if (queryStart >= 0) body.substring(0, queryStart) else body
        // Some generators percent-encode the address part too.
        val to = runCatching { URLDecoder.decode(rawTo, "UTF-8") }.getOrDefault(rawTo)
        var subject = ""
        var message = ""
        if (queryStart >= 0) {
            queryParams(body.substring(queryStart + 1)).forEach { (key, decoded) ->
                when (key) {
                    "subject" -> subject = decoded
                    "body" -> message = decoded
                }
            }
        }
        return FormPrefill(QrType.EMAIL, emailTo = to.trim(), emailSubject = subject, emailBody = message)
    }

    private fun parseSms(value: String): FormPrefill? {
        val body = when {
            value.startsWith("smsto:", ignoreCase = true) -> value.substring("smsto:".length)
            value.startsWith("sms:", ignoreCase = true) -> value.substring("sms:".length)
            else -> return null
        }
        val queryIndex = body.indexOf('?')
        val colonIndex = body.indexOf(':')
        return if (queryIndex >= 0 && (colonIndex < 0 || queryIndex < colonIndex)) {
            // sms:number?body=… variant: the message may itself contain ':',
            // so the query must be handled before any colon split.
            val message = queryParams(body.substring(queryIndex + 1))
                .firstOrNull { it.first == "body" }?.second ?: ""
            FormPrefill(
                QrType.SMS,
                smsNumber = body.substring(0, queryIndex).trim(),
                smsMessage = message.trim()
            )
        } else {
            val parts = body.split(":", limit = 2)
            FormPrefill(
                QrType.SMS,
                smsNumber = parts[0].trim(),
                smsMessage = parts.getOrElse(1) { "" }.trim()
            )
        }
    }

    private fun parseGeo(value: String): FormPrefill? {
        if (!value.startsWith("geo:", ignoreCase = true)) return null
        val coordinates = value.substring("geo:".length).substringBefore('?').split(',')
        if (coordinates.size < 2) return null
        val latitude = coordinates[0].trim()
        val longitude = coordinates[1].trim()
        if (latitude.toDoubleOrNull() == null || longitude.toDoubleOrNull() == null) return null
        return FormPrefill(QrType.GEO, geoLat = latitude, geoLng = longitude)
    }

    /** Properties the contact form can faithfully round-trip. */
    private val EDITABLE_VCARD_KEYS = setOf("BEGIN", "END", "VERSION", "FN", "N", "ORG", "TEL", "EMAIL")

    private fun parseVCard(value: String): FormPrefill? {
        if (!value.startsWith("BEGIN:VCARD", ignoreCase = true)) return null
        var name = ""
        var organization = ""
        var phone = ""
        var email = ""
        var phoneCount = 0
        var emailCount = 0
        // Unfold continuation lines (RFC 6350: CRLF followed by space or tab).
        val unfolded = value.replace("\r\n", "\n").replace("\n ", "").replace("\n\t", "")
        unfolded.lines().forEach { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) return@forEach
            // Property name may carry parameters (TEL;TYPE=CELL) — keep the base name only.
            val key = line.substring(0, idx).substringBefore(';').trim().uppercase()
            val raw = line.substring(idx + 1).trim()
            when (key) {
                "FN" -> if (name.isEmpty()) name = unescapeVCard(raw)
                "ORG" -> if (organization.isEmpty()) organization = unescapeVCard(raw)
                "TEL" -> {
                    phoneCount++
                    if (phone.isEmpty()) phone = raw
                }
                "EMAIL" -> {
                    emailCount++
                    if (email.isEmpty()) email = raw
                }
                else -> {
                    // Editing would silently drop this property when the form
                    // regenerates the card — refuse instead of losing data.
                    if (key !in EDITABLE_VCARD_KEYS && raw.isNotEmpty()) return null
                }
            }
        }
        if (phoneCount > 1 || emailCount > 1) return null
        if (name.isEmpty() && phone.isEmpty() && email.isEmpty()) return null
        return FormPrefill(
            QrType.CONTACT,
            contactName = name,
            contactOrg = organization,
            contactPhone = phone,
            contactEmail = email
        )
    }

    /** Decodes percent-encoded query parameters; malformed values fall back to "". */
    private fun queryParams(query: String): List<Pair<String, String>> =
        query.split('&').mapNotNull { param ->
            val idx = param.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val key = param.substring(0, idx).lowercase()
            val decoded = runCatching {
                URLDecoder.decode(param.substring(idx + 1), "UTF-8")
            }.getOrDefault("")
            key to decoded
        }

    private fun stripPrefix(value: String, prefix: String): String =
        if (value.startsWith(prefix, ignoreCase = true)) value.substring(prefix.length) else value

    private fun unescapeVCard(value: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (val next = value[i + 1]) {
                    'n', 'N' -> out.append('\n')
                    else -> out.append(next)
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }
}
