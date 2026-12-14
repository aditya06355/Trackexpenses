package com.trackexpenses.app.domain.parser

import com.trackexpenses.app.domain.money.MoneyFormat
import java.time.DateTimeException
import java.time.LocalDate
import java.util.Locale

internal data class MoneyHit(
    val minor: Long,
    val currency: String,
    val start: Int,
)

internal object ExpenseText {
    private val amountRegex = Regex(
        "(?:₹|(?<![A-Za-z])(?:rs\\.?|inr|usd|eur)(?![A-Za-z])|\\$|€)\\s*" +
            "([0-9]{1,3}(?:,[0-9]{2,3})*(?:\\.[0-9]{1,2})?|[0-9]+(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE,
    )

    private val otpRegex = Regex("(?i)\\b(otp|one[\\s-]?time password)\\b")
    private val creditRegex = Regex("(?i)\\b(credited|credit of|refund(?:ed)?)\\b")
    private val hardDebitRegex = Regex("(?i)\\b(debited|spent)\\b")
    private val debitSignal = Regex(
        "(?i)(\\b(debited|deducted|spent|withdrawn|purchased?|paid)\\b|" +
            "\\bsent\\s+(?:₹|rs\\.?|inr|\\$|€)|" +
            "\\b(?:txn|transaction)\\s+of\\b|" +
            "\\bpayment\\s+of\\b)",
    )

    private val dateToken =
        "\\d{4}-\\d{2}-\\d{2}|\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4}|\\d{1,2}[- ]?[A-Za-z]{3,9}[- ]?\\d{2,4}"

    private val months = mapOf(
        "jan" to 1,
        "feb" to 2,
        "mar" to 3,
        "apr" to 4,
        "may" to 5,
        "jun" to 6,
        "jul" to 7,
        "aug" to 8,
        "sep" to 9,
        "oct" to 10,
        "nov" to 11,
        "dec" to 12,
    )

    private val merchantPatterns = listOf(
        Regex("(?i)\\bto\\s+vpa\\s+([a-z0-9._-]+@[a-z0-9._-]+)"),
        Regex("(?i)\\b(?:towards\\s+)?upi/([a-z0-9][a-z0-9._@-]{1,48})"),
        Regex("(?i)\\bto\\s+([A-Za-z][A-Za-z0-9 .&'_-]{0,48}?)(?=\\s+via\\b|\\s+from\\b|\\s+on\\b|\\s+upi\\b|\\s+ref\\b|[.,]|$)"),
        Regex("(?i)\\btowards\\s+([A-Za-z][A-Za-z0-9 .&'_-]{0,48}?)(?=\\s+on\\b|\\s+avl\\b|[.,]|$)"),
        Regex("(?i)\\bat\\s+([A-Za-z][A-Za-z0-9 .&'_-]{0,48}?)(?=\\s+on\\b|\\s+avl\\b|[.,]|$)"),
    )

    private val rejectedMerchants = setOf(
        "your", "the", "a/c", "ac", "acct", "account", "savings", "saving",
        "bank", "upi", "inr", "rs", "from", "via", "card",
    )

    fun normalize(raw: String): String {
        return raw.removePrefix("\uFEFF").replace(Regex("\\s+"), " ").trim()
    }

    fun hasOtp(text: String): Boolean = otpRegex.containsMatchIn(text)

    fun isCreditOrRefund(text: String): Boolean {
        if (!creditRegex.containsMatchIn(text)) return false
        return !hardDebitRegex.containsMatchIn(text)
    }

    fun hasDebitSignal(text: String): Boolean = debitSignal.containsMatchIn(text)

    fun debitIndex(text: String): Int = debitSignal.find(text)?.range?.first ?: -1

    fun findMoneyHits(text: String): List<MoneyHit> {
        return amountRegex.findAll(text).mapNotNull { match ->
            val minor = MoneyFormat.parseAmountToken(match.groupValues[1]) ?: return@mapNotNull null
            MoneyHit(
                minor = minor,
                currency = currencyFrom(match.value),
                start = match.range.first,
            )
        }.toList()
    }

    /** Labeled receipt fields may omit a currency symbol. SMS parsing does not use this. */
    fun amountInField(value: String): MoneyHit? {
        chooseAmount(value)?.let { return it }
        findMoneyHits(value).firstOrNull()?.let { return it }
        val match = Regex("([0-9]{1,3}(?:,[0-9]{2,3})*(?:\\.[0-9]{1,2})?|[0-9]+(?:\\.[0-9]{1,2})?)")
            .find(value) ?: return null
        val minor = MoneyFormat.parseAmountToken(match.groupValues[1]) ?: return null
        return MoneyHit(minor, "INR", match.range.first)
    }

    fun chooseAmount(text: String): MoneyHit? {
        val hits = findMoneyHits(text)
        val pool = hits.filter { !isBalanceContext(text, it.start) }
        if (pool.isEmpty()) return null
        val debitAt = debitIndex(text)
        if (debitAt >= 0) {
            val after = pool
                .filter { it.start >= debitAt && it.start - debitAt <= 80 }
                .minByOrNull { it.start }
            if (after != null) return after
            val before = pool
                .filter { it.start < debitAt && debitAt - it.start <= 80 }
                .maxByOrNull { it.start }
            if (before != null) return before
        }
        return pool.first()
    }

    fun extractMerchant(text: String): String? {
        for (pattern in merchantPatterns) {
            val match = pattern.find(text) ?: continue
            val cleaned = cleanMerchant(match.groupValues[1])
            if (cleaned != null) return cleaned
        }
        return null
    }

    fun extractDate(text: String): LocalDate? {
        val onPattern = Regex("(?i)\\bon\\s+($dateToken)")
        val onMatch = onPattern.find(text)
        if (onMatch != null) {
            parseFlexibleDate(onMatch.groupValues[1])?.let { return it }
        }
        val any = Regex("(?i)($dateToken)")
        for (match in any.findAll(text)) {
            parseFlexibleDate(match.groupValues[1])?.let { return it }
        }
        return null
    }

    fun parseFlexibleDate(token: String): LocalDate? {
        val value = token.trim().trimEnd('.', ',', ';')
        Regex("""^(\d{4})-(\d{2})-(\d{2})$""").matchEntire(value)?.let { match ->
            return safeDate(match.groupValues[1].toInt(), match.groupValues[2].toInt(), match.groupValues[3].toInt())
        }
        Regex("""^(\d{1,2})[-/](\d{1,2})[-/](\d{2,4})$""").matchEntire(value)?.let { match ->
            return safeDate(
                expandYear(match.groupValues[3].toInt()),
                match.groupValues[2].toInt(),
                match.groupValues[1].toInt(),
            )
        }
        Regex("""^(\d{1,2})[- ]?([A-Za-z]{3,9})[- ]?(\d{2,4})$""").matchEntire(value)?.let { match ->
            val month = months[match.groupValues[2].take(3).lowercase()] ?: return null
            return safeDate(expandYear(match.groupValues[3].toInt()), month, match.groupValues[1].toInt())
        }
        return null
    }

    fun cleanMerchant(raw: String): String? {
        var value = raw.trim().trimEnd('.', ',', ';', ':')
        value = value.replace(Regex("(?i)\\s+(?:ref|avl|available|upi)\\b.*$"), "").trim()
        if (value.length < 2) return null
        if (value.all { it.isDigit() || it == '*' || it == 'x' || it == 'X' || it == ' ' }) return null
        if (value.lowercase() in rejectedMerchants) return null
        if ('@' in value) {
            val local = value.substringBefore('@')
            val pretty = local.replace('.', ' ').replace('_', ' ').replace('-', ' ').trim()
            if (pretty.length < 2 || pretty.lowercase() in rejectedMerchants || !pretty.any { it.isLetter() }) {
                return null
            }
            return pretty.split(Regex("\\s+")).joinToString(" ") { word ->
                word.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
            }
        }
        return value
    }

    private fun isBalanceContext(text: String, amountStart: Int): Boolean {
        val from = (amountStart - 24).coerceAtLeast(0)
        val prefix = text.substring(from, amountStart).lowercase()
        return listOf("bal", "limit", "lmt", "available").any { prefix.contains(it) }
    }

    private fun currencyFrom(matched: String): String {
        val prefix = matched.lowercase()
        return when {
            prefix.contains("$") || prefix.contains("usd") -> "USD"
            prefix.contains("€") || prefix.contains("eur") -> "EUR"
            else -> "INR"
        }
    }

    private fun expandYear(year: Int): Int = when {
        year >= 100 -> year
        year >= 70 -> 1900 + year
        else -> 2000 + year
    }

    private fun safeDate(year: Int, month: Int, day: Int): LocalDate? {
        if (year !in 1970..2100) return null
        return try {
            LocalDate.of(year, month, day)
        } catch (_: DateTimeException) {
            null
        }
    }
}
