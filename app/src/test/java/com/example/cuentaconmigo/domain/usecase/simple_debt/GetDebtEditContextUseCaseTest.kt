package com.example.cuentaconmigo.domain.usecase.simple_debt

import com.example.cuentaconmigo.domain.model.SimpleDebt
import com.example.cuentaconmigo.domain.model.SimpleDebtKind
import com.example.cuentaconmigo.domain.model.SimpleDebtTransaction
import com.example.cuentaconmigo.domain.model.SimpleDebtTransactionType
import com.example.cuentaconmigo.domain.repository.SimpleDebtRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GetDebtEditContextUseCaseTest {

    private val repo = ContextFakeSimpleDebtRepository()
    private val useCase = GetDebtEditContextUseCase(repo)

    private val movement = SimpleDebtTransaction(
        id = 7, debtId = 3, userId = 1, type = SimpleDebtTransactionType.PAYMENT,
        amount = 100_00L, description = null, date = 0L,
        depositAccountId = 2, linkedTransactionId = 50
    )

    @Test
    fun `returns movement and current balance of its debt`() {
        repo.byLinkedId[50] = movement
        repo.balances[3] = 250_00L
        val ctx = runBlocking { useCase(50) }
        assertEquals(DebtEditContext(movement, 250_00L), ctx)
    }

    @Test
    fun `returns null when the transaction is not linked to a debt movement`() {
        assertNull(runBlocking { useCase(99) })
    }
}

private class ContextFakeSimpleDebtRepository : SimpleDebtRepository {
    val byLinkedId = mutableMapOf<Long, SimpleDebtTransaction>()
    val balances = mutableMapOf<Long, Long>()

    override suspend fun getTransactionByLinkedId(linkedTransactionId: Long) = byLinkedId[linkedTransactionId]
    override fun getCurrentDebt(debtId: Long): Flow<Long> = flowOf(balances[debtId] ?: 0L)

    override fun getActive(userId: Long, kind: SimpleDebtKind): Flow<List<SimpleDebt>> = TODO()
    override fun getById(id: Long): Flow<SimpleDebt?> = TODO()
    override suspend fun create(debt: SimpleDebt): Long = TODO()
    override suspend fun update(debt: SimpleDebt) = TODO()
    override suspend fun delete(debt: SimpleDebt) = TODO()
    override fun getTransactions(debtId: Long): Flow<List<SimpleDebtTransaction>> = TODO()
    override suspend fun insertTransaction(tx: SimpleDebtTransaction): Long = TODO()
    override suspend fun updateTransaction(tx: SimpleDebtTransaction) = TODO()
    override suspend fun deleteTransaction(tx: SimpleDebtTransaction) = TODO()
    override suspend fun hasTransactions(debtId: Long): Boolean = TODO()
    override fun getAllLinkedTransactionIds(): Flow<Set<Long>> = TODO()
    override fun getLinkedTransactionIdsByKind(kind: SimpleDebtKind): Flow<Set<Long>> = TODO()
}
