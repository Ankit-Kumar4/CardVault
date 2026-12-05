package com.ankit.cardvault

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ankit.cardvault.data.BankMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BankMemoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `remembers a bank per bin`() {
        BankMemory.remember(context, "4214241111111111", "HDFC Bank")

        assertEquals("HDFC Bank", BankMemory.recall(context, "4214249999999999"))
        assertNull(BankMemory.recall(context, "5555555555554444"))
    }

    @Test
    fun `ignores blank banks and short pans`() {
        BankMemory.remember(context, "4062281111111111", "   ")
        assertNull(BankMemory.recall(context, "4062281111111111"))

        BankMemory.remember(context, "4214", "Anything")
        assertNull(BankMemory.recall(context, "4214"))
    }
}
