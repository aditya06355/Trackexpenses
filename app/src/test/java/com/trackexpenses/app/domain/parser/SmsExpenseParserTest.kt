package com.trackexpenses.app.domain.parser

import com.trackexpenses.app.domain.model.ExpenseSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class SmsExpenseParserTest {
    @Test
    fun hdfcDebitUsesTransactionAmountNotBalance() {
        val draft = SmsExpenseParser.parse(
            "HDFC Bank: Rs.500.00 debited from A/c **1234 on 14-12-26 to VPA swiggy@okhdfcbank. Avl bal Rs.10,000.00",
        )
        requireNotNull(draft)
        assertEquals(50_000L, draft.amountMinor)
        assertEquals("INR", draft.currency)
        assertEquals("Swiggy", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 14), draft.date)
        assertEquals(ExpenseSource.SMS, draft.source)
    }

    @Test
    fun sbiDebitReadsIndianGroupingAndMonthName() {
        val draft = SmsExpenseParser.parse(
            "Dear Customer, Rs.1,250.00 has been debited from your A/c no. XX1234 on 14Dec26 at AMAZON. Avl Bal Rs.5,000.00 -SBI",
        )
        requireNotNull(draft)
        assertEquals(125_000L, draft.amountMinor)
        assertEquals("AMAZON", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 14), draft.date)
    }

    @Test
    fun upiPaidToMerchant() {
        val draft = SmsExpenseParser.parse("You have paid Rs 250 to SWIGGY via UPI on 14/12/2026")
        requireNotNull(draft)
        assertEquals(25_000L, draft.amountMinor)
        assertEquals("SWIGGY", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 14), draft.date)
    }

    @Test
    fun iciciCardSpendIgnoresAvailableLimit() {
        val draft = SmsExpenseParser.parse(
            "INR 1,499.00 spent on ICICI Bank Card XX1234 on 14-Dec-26 at ZOMATO. Avl Lmt INR 50,000.00",
        )
        requireNotNull(draft)
        assertEquals(149_900L, draft.amountMinor)
        assertEquals("ZOMATO", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 14), draft.date)
    }

    @Test
    fun paytmUsesFallbackDateWhenSmsHasNone() {
        val draft = SmsExpenseParser.parse(
            "Paid Rs.199 to Uber from Paytm wallet",
            fallbackDate = LocalDate.of(2026, 12, 1),
        )
        requireNotNull(draft)
        assertEquals(19_900L, draft.amountMinor)
        assertEquals("Uber", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 1), draft.date)
    }

    @Test
    fun multilineSentMessage() {
        val draft = SmsExpenseParser.parse(
            """
            Sent Rs.249.00
            From HDFC Bank A/C *1234
            To SWIGGY
            On 14/12/26
            Ref 123456789012
            """.trimIndent(),
        )
        requireNotNull(draft)
        assertEquals(24_900L, draft.amountMinor)
        assertEquals("SWIGGY", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 14), draft.date)
    }

    @Test
    fun axisDebitAtMerchant() {
        val draft = SmsExpenseParser.parse(
            "INR 500.00 debited from A/c no. XX1234 on 14-12-26 10:20:30 IST at AMAZON. Avl Bal- INR 1,000.00",
        )
        requireNotNull(draft)
        assertEquals(50_000L, draft.amountMinor)
        assertEquals("AMAZON", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 14), draft.date)
    }

    @Test
    fun kotakUpiVpaBecomesMerchantName() {
        val draft = SmsExpenseParser.parse(
            "Rs.300.00 is debited from A/c no.XXXX1234 on 14-12-26 towards UPI/bigbasket@ybl. Avl bal is Rs.1000.00",
        )
        requireNotNull(draft)
        assertEquals(30_000L, draft.amountMinor)
        assertEquals("Bigbasket", draft.merchant)
        assertEquals(LocalDate.of(2026, 12, 14), draft.date)
    }

    @Test
    fun gpaySentRupeeSymbol() {
        val draft = SmsExpenseParser.parse("You have sent ₹250 to Rahul Sharma")
        requireNotNull(draft)
        assertEquals(25_000L, draft.amountMinor)
        assertEquals("Rahul Sharma", draft.merchant)
        assertNull(draft.date)
    }

    @Test
    fun deductedAlert() {
        val draft = SmsExpenseParser.parse("Rs.80.00 deducted from A/c XX1234 on 02-01-2026 at IRCTC")
        requireNotNull(draft)
        assertEquals(8_000L, draft.amountMinor)
        assertEquals("IRCTC", draft.merchant)
        assertEquals(LocalDate.of(2026, 1, 2), draft.date)
    }

    @Test
    fun cardTxnAlert() {
        val draft = SmsExpenseParser.parse("Txn of INR 450.00 done on card XX1234 at IRCTC on 03-01-2026")
        requireNotNull(draft)
        assertEquals(45_000L, draft.amountMinor)
        assertEquals("IRCTC", draft.merchant)
        assertEquals(LocalDate.of(2026, 1, 3), draft.date)
    }

    @Test
    fun creditIsNotAnExpense() {
        assertNull(
            SmsExpenseParser.parse(
                "Rs.2,000.00 credited to your A/c XX1234 on 14-12-26. Avl bal Rs.9,000.00",
            ),
        )
    }

    @Test
    fun otpIsNotAnExpense() {
        assertNull(SmsExpenseParser.parse("Your OTP is 482193 for payment of Rs 500 at Amazon"))
    }

    @Test
    fun promoWithoutDebitIsIgnored() {
        assertNull(SmsExpenseParser.parse("Shop more and earn rewards on your card"))
    }

    @Test
    fun blankIsIgnored() {
        assertNull(SmsExpenseParser.parse("   "))
    }
}
