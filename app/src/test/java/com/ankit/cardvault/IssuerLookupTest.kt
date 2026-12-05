package com.ankit.cardvault

import com.ankit.cardvault.data.IssuerLookup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IssuerLookupTest {

    @Test
    fun `maps issuer url domains to bank names`() {
        assertEquals("HDFC Bank", IssuerLookup.fromUrl("https://www.hdfcbank.com/"))
        assertEquals("ICICI Bank", IssuerLookup.fromUrl("www.icicibank.com"))
        assertEquals("Axis Bank", IssuerLookup.fromUrl("https://www.axisbank.com"))
        assertEquals("State Bank of India", IssuerLookup.fromUrl("https://onlinesbi.sbi"))
    }

    @Test
    fun `maps preferred names that contain a bank`() {
        assertEquals("HDFC Bank", IssuerLookup.fromPreferredName("HDFC BANK"))
        assertEquals("Kotak Mahindra Bank", IssuerLookup.fromPreferredName("KOTAK 811"))
    }

    @Test
    fun `rejects scheme and product labels`() {
        assertNull(IssuerLookup.fromPreferredName("VISA CREDIT"))
        assertNull(IssuerLookup.fromPreferredName("MASTERCARD"))
        assertNull(IssuerLookup.fromPreferredName("PLATINUM DEBIT"))
        assertNull(IssuerLookup.fromPreferredName(""))
        assertNull(IssuerLookup.fromPreferredName(null))
    }

    @Test
    fun `keeps an unknown but meaningful name`() {
        assertEquals(
            "Saraswat Co-op Bank",
            IssuerLookup.fromPreferredName("Saraswat Co-op Bank")
        )
    }

    @Test
    fun `a learned bank beats everything`() {
        assertEquals(
            "My Bank",
            IssuerLookup.suggest("www.hdfcbank.com", "HDFC BANK", "HDFC Bank", "My Bank")
        )
    }

    @Test
    fun `issuer url beats the preferred name`() {
        assertEquals(
            "HDFC Bank",
            IssuerLookup.suggest("www.hdfcbank.com", "VISA CREDIT", "ICICI Bank", null)
        )
    }

    @Test
    fun `bin table is used when the chip says nothing useful`() {
        assertEquals("HDFC Bank", IssuerLookup.suggest(null, "VISA CREDIT", "HDFC Bank", null))
    }

    @Test
    fun `suggest returns null when nothing useful is present`() {
        assertNull(IssuerLookup.suggest(null, "VISA CREDIT", null, null))
        assertNull(IssuerLookup.suggest(null, null, "", null))
    }
}
