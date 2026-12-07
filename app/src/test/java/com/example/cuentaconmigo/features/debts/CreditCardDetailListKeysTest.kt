package com.example.cuentaconmigo.features.debts

import org.junit.Assert.assertNotEquals
import org.junit.Test

class CreditCardDetailListKeysTest {

    @Test
    fun `transaction and extract with the same id get different list keys`() {
        assertNotEquals(creditCardTxListKey(3L), creditCardExtractListKey(3L))
    }

    @Test
    fun `different transactions get different list keys`() {
        assertNotEquals(creditCardTxListKey(1L), creditCardTxListKey(2L))
    }

    @Test
    fun `different extracts get different list keys`() {
        assertNotEquals(creditCardExtractListKey(1L), creditCardExtractListKey(2L))
    }
}
