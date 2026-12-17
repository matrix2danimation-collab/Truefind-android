package app.truefind.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentReceiptTest {
    @Test fun acceptedAndReplay() {
        for (kind in listOf("coins", "plan")) for (fresh in listOf(true, false))
            assertTrue(PaymentReceipt.confirmed(true, null, kind, fresh))
    }
    @Test fun pendingOrIncomplete() {
        assertFalse(PaymentReceipt.confirmed(true, true, "coins", true))
        assertFalse(PaymentReceipt.confirmed(false, null, "coins", true))
        assertFalse(PaymentReceipt.confirmed(true, null, "coins", null))
        assertFalse(PaymentReceipt.confirmed(true, null, "other", false))
        assertFalse(PaymentReceipt.confirmed("true", null, "plan", true))
    }
}
