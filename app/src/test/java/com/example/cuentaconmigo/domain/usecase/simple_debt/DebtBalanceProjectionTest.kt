package com.example.cuentaconmigo.domain.usecase.simple_debt

import com.example.cuentaconmigo.domain.model.SimpleDebtTransaction
import com.example.cuentaconmigo.domain.model.SimpleDebtTransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtBalanceProjectionTest {

    private fun tx(type: SimpleDebtTransactionType, amount: Long) = SimpleDebtTransaction(
        id = 1, debtId = 1, userId = 1, type = type, amount = amount,
        description = null, date = 0L, depositAccountId = null, linkedTransactionId = null
    )

    @Test
    fun `increasing a payment lowers the balance`() {
        val original = tx(SimpleDebtTransactionType.PAYMENT, 100)
        assertEquals(
            50L,
            projectBalanceAfterEdit(150, original, original.copy(amount = 200))
        )
    }

    @Test
    fun `decreasing a payment raises the balance`() {
        val original = tx(SimpleDebtTransactionType.PAYMENT, 100)
        assertEquals(180L, projectBalanceAfterEdit(100, original, original.copy(amount = 20)))
    }

    @Test
    fun `increasing a collection lowers the balance`() {
        val original = tx(SimpleDebtTransactionType.COLLECTION, 100)
        assertEquals(-50L, projectBalanceAfterEdit(0, original, original.copy(amount = 150)))
    }

    @Test
    fun `decreasing a loan received lowers the balance`() {
        val original = tx(SimpleDebtTransactionType.LOAN_RECEIVED, 500)
        assertEquals(300L, projectBalanceAfterEdit(500, original, original.copy(amount = 300)))
    }

    @Test
    fun `increasing a loan given raises the balance`() {
        val original = tx(SimpleDebtTransactionType.LOAN_GIVEN, 500)
        assertEquals(800L, projectBalanceAfterEdit(500, original, original.copy(amount = 800)))
    }

    @Test
    fun `decreasing interest lowers the balance`() {
        val original = tx(SimpleDebtTransactionType.INTEREST, 100)
        assertEquals(-20L, projectBalanceAfterEdit(30, original, original.copy(amount = 50)))
    }

    @Test
    fun `edit that changes nothing keeps the balance`() {
        for (type in SimpleDebtTransactionType.values()) {
            val original = tx(type, 100)
            assertEquals(type.name, 70L, projectBalanceAfterEdit(70, original, original.copy(description = "x")))
        }
    }

    @Test
    fun `deleting each type reverses its effect`() {
        assertEquals(0L, projectBalanceAfterDelete(100, tx(SimpleDebtTransactionType.LOAN_RECEIVED, 100)))
        assertEquals(0L, projectBalanceAfterDelete(100, tx(SimpleDebtTransactionType.LOAN_GIVEN, 100)))
        assertEquals(0L, projectBalanceAfterDelete(100, tx(SimpleDebtTransactionType.INTEREST, 100)))
        assertEquals(150L, projectBalanceAfterDelete(100, tx(SimpleDebtTransactionType.PAYMENT, 50)))
        assertEquals(150L, projectBalanceAfterDelete(100, tx(SimpleDebtTransactionType.COLLECTION, 50)))
    }

    @Test
    fun `deleting a loan received that is already paid goes negative`() {
        assertEquals(-60L, projectBalanceAfterDelete(40, tx(SimpleDebtTransactionType.LOAN_RECEIVED, 100)))
    }

    @Test
    fun `only types with a deposit account expose the selector`() {
        assertTrue(SimpleDebtTransactionType.PAYMENT.hasDepositAccount())
        assertTrue(SimpleDebtTransactionType.LOAN_RECEIVED.hasDepositAccount())
        assertTrue(SimpleDebtTransactionType.LOAN_GIVEN.hasDepositAccount())
        assertTrue(SimpleDebtTransactionType.COLLECTION.hasDepositAccount())
        assertFalse(SimpleDebtTransactionType.INTEREST.hasDepositAccount())
    }
}
