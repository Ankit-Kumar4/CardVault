package com.ankit.cardvault

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ankit.cardvault.data.BinDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BinDatabaseTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `resolves known indian bins`() {
        assertEquals("HDFC Bank", BinDatabase.bankFor(context, "4214241234567890"))
        assertEquals("ICICI Bank", BinDatabase.bankFor(context, "4055330000000000"))
        assertEquals("Axis Bank", BinDatabase.bankFor(context, "4062280000000000"))
    }

    @Test
    fun `unknown or short pans return null`() {
        assertNull(BinDatabase.bankFor(context, "9999990000000000"))
        assertNull(BinDatabase.bankFor(context, "4214"))
        assertNull(BinDatabase.bankFor(context, null))
    }

    @Test
    fun `bundled table is actually populated`() {
        assertTrue(
            "expected a substantial BIN table, got ${BinDatabase.size(context)}",
            BinDatabase.size(context) > 5000
        )
    }
}
