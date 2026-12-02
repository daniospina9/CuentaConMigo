package com.example.cuentaconmigo.features.debts

import com.example.cuentaconmigo.domain.model.SimpleDebtTransaction
import com.example.cuentaconmigo.domain.model.SimpleDebtTransactionType
import com.example.cuentaconmigo.domain.usecase.simple_debt.DebtEditContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LinkedDebtActionsTest {

    private val job = Job()
    private val scope = CoroutineScope(job + Dispatchers.Unconfined)

    private val saved = mutableListOf<SimpleDebtTransaction>()
    private val errors = mutableListOf<String>()
    private var deletes = 0

    /** Per linked id: a gate the test completes to release the load, or a ready value. */
    private val gates = mutableMapOf<Long, CompletableDeferred<DebtEditContext?>>()
    private var loadFailure: Throwable? = null

    private val actions = LinkedDebtActions(
        scope = scope,
        getContext = { id ->
            loadFailure?.let { throw it }
            gates.getValue(id).await()
        },
        updateDebtTx = { saved += it },
        onError = { errors += it }
    )

    @After
    fun tearDown() { job.cancel() }

    private fun payment(id: Long, amount: Long = 100_00L) = SimpleDebtTransaction(
        id = id, debtId = 3, userId = 1, type = SimpleDebtTransactionType.PAYMENT,
        amount = amount, description = null, date = 0L,
        depositAccountId = 2, linkedTransactionId = id + 100
    )

    /** Removing a received loan lowers the balance by its amount (removing a payment raises it). */
    private fun loan(id: Long) = payment(id).copy(type = SimpleDebtTransactionType.LOAN_RECEIVED)

    private fun ready(linkedId: Long, ctx: DebtEditContext?) {
        gates[linkedId] = CompletableDeferred(ctx)
    }

    // --- edit ---

    @Test
    fun `submit with non-negative projection saves immediately`() {
        val tx = payment(1)
        ready(101, DebtEditContext(tx, currentBalance = 500_00L))
        actions.requestEdit(101)
        assertEquals(tx, actions.editing.value?.tx)

        actions.submitEdit(tx.copy(amount = 200_00L)) // 500 + 100 - 200 = 400

        assertEquals(listOf(tx.copy(amount = 200_00L)), saved)
        assertNull(actions.negativeEdit.value)
        assertNull(actions.editing.value)
    }

    @Test
    fun `submit with negative projection warns and saves only on confirm`() {
        val tx = payment(1)
        ready(101, DebtEditContext(tx, currentBalance = 50_00L))
        actions.requestEdit(101)
        val edited = tx.copy(amount = 200_00L) // 50 + 100 - 200 = -50

        actions.submitEdit(edited)

        assertEquals(-50_00L, actions.negativeEdit.value?.projectedBalance)
        assertEquals(emptyList<SimpleDebtTransaction>(), saved)

        actions.confirmNegativeEdit()

        assertEquals(listOf(edited), saved)
        assertNull(actions.negativeEdit.value)
    }

    @Test
    fun `cancelling the negative edit warning does not save`() {
        val tx = payment(1)
        ready(101, DebtEditContext(tx, currentBalance = 50_00L))
        actions.requestEdit(101)
        actions.submitEdit(tx.copy(amount = 200_00L))

        actions.cancelNegativeEdit()
        actions.confirmNegativeEdit()

        assertEquals(emptyList<SimpleDebtTransaction>(), saved)
        assertNull(actions.negativeEdit.value)
    }

    @Test
    fun `requestEdit reports not editable when there is no debt movement`() {
        ready(101, null)
        actions.requestEdit(101)
        assertNull(actions.editing.value)
        assertEquals(1, errors.size)
    }

    @Test
    fun `requestEdit reports load errors`() {
        loadFailure = IllegalStateException("boom")
        actions.requestEdit(101)
        assertNull(actions.editing.value)
        assertEquals(listOf("boom"), errors)
    }

    @Test
    fun `latest requestEdit wins when an earlier load finishes later`() {
        val first = CompletableDeferred<DebtEditContext?>()
        val second = CompletableDeferred<DebtEditContext?>()
        gates[101] = first
        gates[102] = second
        val ctx1 = DebtEditContext(payment(1), 10_00L)
        val ctx2 = DebtEditContext(payment(2), 20_00L)

        actions.requestEdit(101)
        actions.requestEdit(102)
        second.complete(ctx2)
        first.complete(ctx1)

        assertEquals(ctx2, actions.editing.value)
        assertEquals(emptyList<String>(), errors)
    }

    @Test
    fun `superseded requestEdit does not report cancellation as an error`() {
        gates[101] = CompletableDeferred()
        ready(102, DebtEditContext(payment(2), 20_00L))

        actions.requestEdit(101)
        actions.requestEdit(102)

        assertEquals(emptyList<String>(), errors)
        assertNotNull(actions.editing.value)
    }

    // --- delete ---

    @Test
    fun `guardDelete with negative projection asks and cancel does not delete`() {
        ready(101, DebtEditContext(loan(1), currentBalance = 50_00L)) // 50 - 100 = -50

        actions.guardDelete(101) { deletes++ }

        assertEquals(-50_00L, actions.negativeDeleteBalance.value)
        assertEquals(0, deletes)

        actions.cancelNegativeDelete()
        actions.confirmNegativeDelete()

        assertEquals(0, deletes)
        assertNull(actions.negativeDeleteBalance.value)
    }

    @Test
    fun `guardDelete with negative projection deletes on confirm`() {
        ready(101, DebtEditContext(loan(1), currentBalance = 50_00L))

        actions.guardDelete(101) { deletes++ }
        actions.confirmNegativeDelete()

        assertEquals(1, deletes)
        assertNull(actions.negativeDeleteBalance.value)
    }

    @Test
    fun `guardDelete with non-negative projection deletes immediately`() {
        ready(101, DebtEditContext(loan(1), currentBalance = 500_00L)) // 500 - 100 = 400

        actions.guardDelete(101) { deletes++ }

        assertEquals(1, deletes)
        assertNull(actions.negativeDeleteBalance.value)
    }

    @Test
    fun `guardDelete deletes when the row is not debt-linked`() {
        ready(101, null)

        actions.guardDelete(101) { deletes++ }

        assertEquals(1, deletes)
        assertEquals(emptyList<String>(), errors)
    }

    @Test
    fun `guardDelete does not delete and reports the error when the load fails`() {
        loadFailure = IllegalStateException("boom")

        actions.guardDelete(101) { deletes++ }

        assertEquals(0, deletes)
        assertNull(actions.negativeDeleteBalance.value)
        assertEquals(listOf("boom"), errors)
    }

    @Test
    fun `latest guardDelete wins when an earlier load finishes later`() {
        val first = CompletableDeferred<DebtEditContext?>()
        val second = CompletableDeferred<DebtEditContext?>()
        gates[101] = first
        gates[102] = second
        var deletedFirst = 0
        var deletedSecond = 0

        actions.guardDelete(101) { deletedFirst++ }
        actions.guardDelete(102) { deletedSecond++ }
        second.complete(DebtEditContext(loan(2), 50_00L))
        first.complete(DebtEditContext(loan(1), 50_00L))
        actions.confirmNegativeDelete()

        assertEquals(0, deletedFirst)
        assertEquals(1, deletedSecond)
        assertEquals(emptyList<String>(), errors)
    }
}
