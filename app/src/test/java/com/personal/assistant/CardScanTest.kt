package com.personal.assistant

import com.personal.assistant.files.CardScan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardScanTest {
    @Test fun englishCard() {
        val c = CardScan.contact(listOf(
            "Nile Solutions Ltd", "Sara Ahmed Ali", "Sales Manager", "Mobile: +249 91 234 5678",
            "Fax: 0183 123456", "sara@nile.com", "www.nile.com", "12 Africa Street, Khartoum"
        ))
        assertEquals("Sara Ahmed Ali", c.name)
        assertEquals("Nile Solutions Ltd", c.company)
        assertEquals("Sales Manager", c.title)
        assertEquals("+249912345678", c.phone)
        assertEquals("", c.secondPhone)
        assertEquals("sara@nile.com", c.email)
        assertEquals("www.nile.com", c.website)
        assertEquals("12 Africa Street, Khartoum", c.address)
    }

    @Test fun arabicCard() {
        val c = CardScan.contact(listOf("شركة النيل للتجارة", "محمد عثمان حسن", "مهندس مبيعات", "جوال: ٠٩١٢٣٤٥٦٧٨"))
        assertEquals("محمد عثمان حسن", c.name)
        assertEquals("شركة النيل للتجارة", c.company)
        assertEquals("مهندس مبيعات", c.title)
        assertEquals("0912345678", c.phone)
    }

    @Test fun englishReceipt() {
        val r = CardScan.receipt(listOf("CITY MARKET", "Date: 24/12/2026", "Milk 3.50", "Subtotal 1,200.00", "Tax 50.00", "TOTAL 1,250.00", "Cash 2000"))
        assertEquals("1250", r.amount)
        assertEquals("CITY MARKET", r.what)
        assertEquals("2026-12-24", r.date)
    }

    @Test fun arabicReceipt() {
        val r = CardScan.receipt(listOf("مطعم السلام", "المجموع الفرعي ٤٠", "الإجمالي", "٤٥٫٥٠"))
        assertEquals("45.5", r.amount)
        assertEquals("مطعم السلام", r.what)
    }

    @Test fun noTotalIsNeverGuessed() {
        assertEquals("", CardScan.receipt(listOf("Shop", "Item 9999", "Phone 0912345678")).amount)
        assertEquals("", CardScan.receipt(listOf("31/02/2026")).date)
    }

    @Test fun commands() {
        assertEquals(CardScan.Kind.CARD, CardScan.command("أضف البطاقة إلى جهات الاتصال"))
        assertEquals(CardScan.Kind.RECEIPT, CardScan.command("Record receipt."))
        assertNull(CardScan.command("بطاقة"))
    }
}
