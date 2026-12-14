package com.trackexpenses.app.domain.money

object MoneyFormat {
    fun parseAmountToken(token: String): Long? {
        val cleaned = token.trim().replace(",", "")
        if (!cleaned.matches(Regex("""\d+(\.\d{1,2})?"""))) return null
        val parts = cleaned.split('.')
        val whole = parts[0].toLongOrNull() ?: return null
        val fraction = if (parts.size == 1) 0L else parts[1].padEnd(2, '0').toLong()
        val minor = whole * 100 + fraction
        return minor.takeIf { it > 0 }
    }

    fun parseUserAmount(input: String): Long? {
        var cleaned = input.trim()
            .replace("₹", "")
            .replace("$", "")
            .replace("€", "")
            .replace(",", "")
            .replace(" ", "")
        cleaned = cleaned.removePrefix("INR").removePrefix("inr")
        cleaned = cleaned.removePrefix("Rs.").removePrefix("Rs").removePrefix("rs.")
        if (!cleaned.matches(Regex("""\d+(\.\d{1,2})?"""))) return null
        return parseAmountToken(cleaned)
    }

    fun format(amountMinor: Long, currency: String): String {
        val negative = amountMinor < 0
        val abs = kotlin.math.abs(amountMinor)
        val whole = abs / 100
        val fraction = (abs % 100).toString().padStart(2, '0')
        val grouped = if (currency == "INR") groupIndian(whole) else groupWestern(whole)
        val symbol = when (currency) {
            "INR" -> "₹"
            "USD" -> "$"
            "EUR" -> "€"
            else -> "$currency "
        }
        return (if (negative) "-" else "") + symbol + grouped + "." + fraction
    }

    fun toInput(amountMinor: Long): String {
        val abs = kotlin.math.abs(amountMinor)
        val whole = abs / 100
        val fraction = (abs % 100).toInt()
        val body = if (fraction == 0) whole.toString() else "$whole.${fraction.toString().padStart(2, '0')}"
        return if (amountMinor < 0) "-$body" else body
    }

    private fun groupIndian(value: Long): String {
        val digits = value.toString()
        if (digits.length <= 3) return digits
        val head = digits.length - 3
        val builder = StringBuilder()
        val remainder = head % 2
        if (remainder != 0) {
            builder.append(digits.substring(0, remainder))
            builder.append(',')
        }
        var index = remainder
        while (index < head) {
            builder.append(digits.substring(index, index + 2))
            builder.append(',')
            index += 2
        }
        builder.append(digits.substring(head))
        return builder.toString()
    }

    private fun groupWestern(value: Long): String {
        return value.toString()
            .reversed()
            .chunked(3)
            .joinToString(",")
            .reversed()
    }
}
