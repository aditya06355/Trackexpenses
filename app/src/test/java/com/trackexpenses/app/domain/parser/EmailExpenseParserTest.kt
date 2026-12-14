package com.trackexpenses.app.domain.parser

import com.trackexpenses.app.domain.model.ExpenseSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Base64

class EmailExpenseParserTest {
    @Test
    fun receiptWithMerchantDateAndTotal() {
        val draft = EmailExpenseParser.parsePlainText(
            """
            Thanks for your order
            Merchant: Amazon
            Date: 14 Dec 2026
            Total: ₹1,299.00
            """.trimIndent(),
        )
        requireNotNull(draft)
        assertEquals(129_900L, draft.amountMinor)
        assertEquals("INR", draft.currency)
        assertEquals("Amazon", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 14), draft.date)
        assertEquals(ExpenseSource.EMAIL, draft.source)
    }

    @Test
    fun prefersTotalOverSubtotal() {
        val draft = EmailExpenseParser.parsePlainText(
            """
            Merchant: Cafe
            Subtotal: ₹100.00
            Total: ₹120.00
            Date: 14 Dec 2026
            """.trimIndent(),
        )
        requireNotNull(draft)
        assertEquals(12_000L, draft.amountMinor)
        assertEquals("Cafe", draft.merchant)
    }

    @Test
    fun usdAmountPaidAndIsoDate() {
        val draft = EmailExpenseParser.parsePlainText(
            """
            Amount Paid: ${'$'}12.50
            Paid to: Spotify
            Transaction date: 2026-12-14
            """.trimIndent(),
        )
        requireNotNull(draft)
        assertEquals(1_250L, draft.amountMinor)
        assertEquals("USD", draft.currency)
        assertEquals("Spotify", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 14), draft.date)
    }

    @Test
    fun orderTotalWithoutCurrencySymbol() {
        val draft = EmailExpenseParser.parsePlainText(
            """
            Store: BigBasket
            Order date: 14/12/2026
            Order total: 499
            """.trimIndent(),
        )
        requireNotNull(draft)
        assertEquals(49_900L, draft.amountMinor)
        assertEquals("BigBasket", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 14), draft.date)
    }

    @Test
    fun bankAlertFallsBackToSmsRulesButStaysEmail() {
        val draft = EmailExpenseParser.parsePlainText(
            "Your account has been debited with INR 899.00 on 01-Dec-2026 towards NETFLIX.",
        )
        requireNotNull(draft)
        assertEquals(89_900L, draft.amountMinor)
        assertEquals("NETFLIX", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 1), draft.date)
        assertEquals(ExpenseSource.EMAIL, draft.source)
    }

    @Test
    fun creditAlertIsNotAnExpense() {
        assertNull(
            EmailExpenseParser.parsePlainText(
                "Amount: INR 5,000.00 has been credited to your account on 14-12-2026",
            ),
        )
    }

    @Test
    fun refundIsNotAnExpense() {
        assertNull(EmailExpenseParser.parsePlainText("Refund of ₹200 from Amazon was issued on 14-12-2026"))
    }

    @Test
    fun otpEmailIsIgnored() {
        assertNull(EmailExpenseParser.parsePlainText("Your OTP is 119922. Total: ₹10 will not be captured."))
    }

    @Test
    fun plainTextImportDoesNotTreatBodyAsHeaders() {
        val draft = EmailExpenseParser.parseImported(
            "receipt.txt",
            "Merchant: Bookshop\nTotal: Rs.250.00\nDate: 02-12-2026",
        )
        requireNotNull(draft)
        assertEquals(25_000L, draft.amountMinor)
        assertEquals("Bookshop", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 2), draft.date)
    }

    @Test
    fun quotedPrintableEml() {
        val eml = """
            MIME-Version: 1.0
            Subject: Receipt
            Content-Type: text/plain; charset=UTF-8
            Content-Transfer-Encoding: quoted-printable

            Thanks for shopping at =
            Bookshop.
            Merchant: Bookshop
            Total: Rs.250.00
            Date: 02-12-2026
        """.trimIndent()
        val draft = EmailExpenseParser.parseEml(eml)
        requireNotNull(draft)
        assertEquals(25_000L, draft.amountMinor)
        assertEquals("Bookshop", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 2), draft.date)
        assertTrue(draft.rawText.contains("Bookshop"))
        assertTrue(!draft.rawText.contains("=0"))
    }

    @Test
    fun multipartEmlPrefersPlainPart() {
        val eml = """
            MIME-Version: 1.0
            Subject: Receipt
            Content-Type: multipart/alternative; boundary=bnd

            --bnd
            Content-Type: text/plain; charset=UTF-8

            Merchant: Plain Shop
            Total: Rs 10.00
            Date: 2026-12-05

            --bnd
            Content-Type: text/html; charset=UTF-8

            <html><body>Merchant: Html Shop Total: Rs 999.00</body></html>

            --bnd--
        """.trimIndent()
        val draft = EmailExpenseParser.parseEml(eml)
        requireNotNull(draft)
        assertEquals(1_000L, draft.amountMinor)
        assertEquals("Plain Shop", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 5), draft.date)
    }

    @Test
    fun subjectOnlyDebitIsParsed() {
        val eml = """
            MIME-Version: 1.0
            Subject: Debited INR 80.00 at IRCTC on 03-12-2026
            Content-Type: text/plain; charset=UTF-8

            See the transaction in your banking app.
        """.trimIndent()
        val draft = EmailExpenseParser.parseEml(eml)
        requireNotNull(draft)
        assertEquals(8_000L, draft.amountMinor)
        assertEquals("IRCTC", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 3), draft.date)
    }

    @Test
    fun base64BodyIsDecoded() {
        val body = "Merchant: Audio\nTotal: Rs 15.00\nDate: 2026-12-06"
        val encoded = Base64.getEncoder().encodeToString(body.toByteArray())
        val eml = """
            |MIME-Version: 1.0
            |Subject: Receipt
            |Content-Type: text/plain; charset=UTF-8
            |Content-Transfer-Encoding: base64
            |
            |$encoded
        """.trimMargin()
        val draft = EmailExpenseParser.parseEml(eml)
        requireNotNull(draft)
        assertEquals(1_500L, draft.amountMinor)
        assertEquals("Audio", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 6), draft.date)
    }

    @Test
    fun garbageEmlIsNotAnExpense() {
        assertNull(EmailExpenseParser.parseEml("not an email"))
    }

    @Test
    fun mailboxConnectorIsNotConnected() = runBlocking {
        assertTrue(NoMailboxConnected.fetchRecent().isEmpty())
    }
}
