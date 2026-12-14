package com.trackexpenses.app.domain.parser

import com.trackexpenses.app.domain.model.ExpenseSource
import java.time.LocalDate
import java.util.Base64

/**
 * Parses a pasted receipt, a bank alert, or a .eml file into a draft.
 * Amount, merchant, and date are suggestions. Nothing is stored here.
 *
 * Live mailbox access is intentionally absent. Implement [EmailMessageSource]
 * later and pass each [EmailMessage] through [parseMessage].
 */
object EmailExpenseParser {
    private val fieldRegex = Regex(
        "(?i)(?<![a-z])(grand total|order total|amount paid|total paid|total amount|" +
            "amount debited|debit amount|transaction date|order date|payment date|" +
            "paid to|merchant|vendor|store|biller|subtotal|tax|shipping|tip|total|amount|date)\\s*(?::|-)",
    )

    private val amountLabelOrder = listOf(
        "grand total",
        "order total",
        "amount paid",
        "total paid",
        "total amount",
        "amount debited",
        "debit amount",
        "total",
        "amount",
    )

    private val strongAmountLabels = amountLabelOrder.toSet() - "amount"

    private val merchantLabels = listOf("merchant", "paid to", "vendor", "store", "biller")
    private val dateLabels = listOf("transaction date", "order date", "payment date", "date")

    fun parseMessage(message: EmailMessage, fallbackDate: LocalDate? = null): ParsedExpenseDraft? {
        val readable = listOfNotNull(
            message.subject?.takeIf { it.isNotBlank() }?.let { "Subject: $it" },
            message.body.takeIf { it.isNotBlank() },
        ).joinToString("\n")
        return parsePlainText(readable, fallbackDate)
    }

    fun parsePlainText(text: String, fallbackDate: LocalDate? = null): ParsedExpenseDraft? {
        val original = text.removePrefix("\uFEFF").trim()
        if (original.isEmpty()) return null
        val normalized = ExpenseText.normalize(original)
        if (ExpenseText.hasOtp(normalized)) return null
        if (ExpenseText.isCreditOrRefund(normalized)) return null
        val structured = structuredDraft(normalized, original)
        val draft = structured ?: SmsExpenseParser.parse(original, fallbackDate)
        if (draft == null) return null
        return draft.copy(
            source = ExpenseSource.EMAIL,
            rawText = original.take(8000),
            date = draft.date ?: fallbackDate,
        )
    }

    fun parseEml(eml: String, fallbackDate: LocalDate? = null): ParsedExpenseDraft? {
        val message = EmlReader.read(eml)
        return parseMessage(message, fallbackDate)
    }

    fun parseImported(fileName: String?, text: String, fallbackDate: LocalDate? = null): ParsedExpenseDraft? {
        val name = fileName?.lowercase().orEmpty()
        val useEml = name.endsWith(".eml") || looksLikeEml(text)
        return if (useEml) parseEml(text, fallbackDate) else parsePlainText(text, fallbackDate)
    }

    private fun looksLikeEml(text: String): Boolean {
        val head = text.take(2000).lowercase()
        return head.contains("mime-version:") ||
            head.contains("content-type:") ||
            head.contains("content-transfer-encoding:")
    }

    private fun structuredDraft(normalized: String, original: String): ParsedExpenseDraft? {
        val fields = fields(normalized)
        val amountLabel = amountLabelOrder.firstOrNull { it in fields } ?: return null
        val amountValue = fields.getValue(amountLabel)
        val money = ExpenseText.amountInField(amountValue) ?: return null
        val merchant = merchantLabels.firstNotNullOfOrNull { label ->
            fields[label]?.let { ExpenseText.cleanMerchant(it) }
        } ?: ExpenseText.extractMerchant(normalized)
        if (amountLabel !in strongAmountLabels && merchant == null && !ExpenseText.hasDebitSignal(normalized)) {
            return null
        }
        val date = dateLabels.firstNotNullOfOrNull { label ->
            fields[label]?.let { ExpenseText.extractDate(it) ?: ExpenseText.parseFlexibleDate(it) }
        } ?: ExpenseText.extractDate(normalized)
        return ParsedExpenseDraft(
            amountMinor = money.minor,
            currency = money.currency,
            merchant = merchant,
            date = date,
            source = ExpenseSource.EMAIL,
            rawText = original.take(8000),
        )
    }

    private fun fields(text: String): Map<String, String> {
        val matches = fieldRegex.findAll(text).toList()
        if (matches.isEmpty()) return emptyMap()
        val map = linkedMapOf<String, String>()
        for (index in matches.indices) {
            val label = matches[index].groupValues[1].lowercase()
            val start = matches[index].range.last + 1
            val end = if (index + 1 < matches.size) matches[index + 1].range.first else text.length
            val value = text.substring(start, end).trim().trimEnd('.', ',', ';')
            if (value.isNotEmpty() && label !in map) {
                map[label] = value
            }
        }
        return map
    }
}

internal object EmlReader {
    fun read(eml: String): EmailMessage {
        val normalized = eml.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        val splitAt = normalized.indexOf("\n\n")
        val headerPart = if (splitAt >= 0) normalized.substring(0, splitAt) else normalized
        val bodyPart = if (splitAt >= 0) normalized.substring(splitAt + 2) else ""
        val headers = parseHeaders(headerPart)
        val contentType = headers["content-type"].orEmpty()
        val encoding = headers["content-transfer-encoding"].orEmpty()
        val body = if (contentType.contains("multipart", ignoreCase = true)) {
            val boundary = Regex("""boundary="?([^";]+)"""", RegexOption.IGNORE_CASE)
                .find(contentType)
                ?.groupValues
                ?.get(1)
                ?.trim()
            if (boundary.isNullOrEmpty()) {
                decodeTransfer(bodyPart, encoding)
            } else {
                extractBestPart(bodyPart, boundary)
            }
        } else {
            decodeTransfer(bodyPart, encoding)
        }
        val text = if (contentType.contains("text/html", ignoreCase = true) || body.trimStart().startsWith("<")) {
            stripHtml(body)
        } else {
            body.trim()
        }
        return EmailMessage(
            subject = headers["subject"],
            body = text.trim(),
            from = headers["from"],
        )
    }

    private fun parseHeaders(headerBlock: String): Map<String, String> {
        val unfolded = headerBlock.replace(Regex("\n[ \t]+"), " ")
        val map = linkedMapOf<String, String>()
        for (line in unfolded.split('\n')) {
            val index = line.indexOf(':')
            if (index <= 0) continue
            val key = line.substring(0, index).trim().lowercase()
            val value = line.substring(index + 1).trim()
            if (key !in map) map[key] = value
        }
        return map
    }

    private fun extractBestPart(body: String, boundary: String): String {
        var plain: String? = null
        var html: String? = null
        for (part in body.split("--$boundary")) {
            val trimmed = part.trim()
            if (trimmed.isEmpty() || trimmed == "--") continue
            val splitAt = part.indexOf("\n\n")
            val headerText = if (splitAt >= 0) part.substring(0, splitAt) else part
            val partBody = if (splitAt >= 0) part.substring(splitAt + 2) else ""
            val headers = parseHeaders(headerText.trim())
            val type = headers["content-type"].orEmpty()
            val encoding = headers["content-transfer-encoding"].orEmpty()
            val decoded = decodeTransfer(partBody.trim().removeSuffix("--").trim(), encoding)
            if (type.contains("text/plain", ignoreCase = true) && plain == null) plain = decoded
            if (type.contains("text/html", ignoreCase = true) && html == null) html = decoded
        }
        return plain?.trim() ?: html?.let { stripHtml(it) }.orEmpty()
    }

    private fun decodeTransfer(body: String, encoding: String): String {
        return when {
            encoding.contains("quoted-printable", ignoreCase = true) -> decodeQuotedPrintable(body)
            encoding.contains("base64", ignoreCase = true) -> decodeBase64(body)
            else -> body
        }
    }

    private fun decodeQuotedPrintable(input: String): String {
        val withoutSoftBreaks = input.replace(Regex("=\n"), "")
        val bytes = ArrayList<Byte>(withoutSoftBreaks.length)
        var index = 0
        while (index < withoutSoftBreaks.length) {
            val char = withoutSoftBreaks[index]
            val hex = index + 2 < withoutSoftBreaks.length &&
                withoutSoftBreaks[index + 1].isHex() &&
                withoutSoftBreaks[index + 2].isHex()
            if (char == '=' && hex) {
                val value = withoutSoftBreaks.substring(index + 1, index + 3).toInt(16)
                bytes.add(value.toByte())
                index += 3
            } else {
                val code = char.code
                if (code in 0..255) bytes.add(code.toByte())
                index++
            }
        }
        return bytes.toByteArray().toString(Charsets.UTF_8)
    }

    private fun decodeBase64(body: String): String {
        return runCatching {
            String(Base64.getMimeDecoder().decode(body), Charsets.UTF_8)
        }.getOrDefault(body)
    }

    private fun stripHtml(html: String): String {
        return html
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p>"), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&#8377;", "₹")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
    }

    private fun Char.isHex(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
}
