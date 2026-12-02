package com.example.cuentaconmigo.domain.usecase.simple_debt

import com.example.cuentaconmigo.domain.model.AccountTotal
import com.example.cuentaconmigo.domain.model.SimpleDebt
import com.example.cuentaconmigo.domain.model.SimpleDebtKind
import com.example.cuentaconmigo.domain.model.SimpleDebtTransaction
import com.example.cuentaconmigo.domain.model.SimpleDebtTransactionType
import com.example.cuentaconmigo.domain.model.Transaction
import com.example.cuentaconmigo.domain.model.TransactionType
import com.example.cuentaconmigo.domain.repository.SimpleDebtRepository
import com.example.cuentaconmigo.domain.repository.TransactionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

class UpdateSimpleDebtTransactionUseCaseTest {

    private val debtRepo = FakeSimpleDebtRepository()
    private val txRepo = FakeTransactionRepository()
    private val useCase = UpdateSimpleDebtTransactionUseCase(debtRepo, txRepo)

    private val linked = Transaction(
        id = 50, userId = 1, depositAccountId = 2, destinationAccountId = 10,
        type = TransactionType.EXPENSE, amount = 100_00L,
        date = LocalDate.of(2026, 1, 5), description = "Old description"
    )

    private fun millisOf(date: LocalDate) =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun debtTx(
        type: SimpleDebtTransactionType = SimpleDebtTransactionType.PAYMENT,
        linkedId: Long? = 50
    ) = SimpleDebtTransaction(
        id = 7, debtId = 3, userId = 1, type = type, amount = 100_00L,
        description = "Old description", date = millisOf(LocalDate.of(2026, 1, 5)),
        depositAccountId = 2, linkedTransactionId = linkedId
    )

    private fun run(tx: SimpleDebtTransaction) = runBlocking { useCase(tx) }

    @Test
    fun `without linked id only the movement is updated`() {
        val edited = debtTx(linkedId = null).copy(amount = 1L)
        run(edited)
        assertEquals(listOf(edited), debtRepo.updated)
        assertTrue(txRepo.updated.isEmpty())
    }

    @Test
    fun `missing linked transaction is tolerated`() {
        run(debtTx())
        assertEquals(1, debtRepo.updated.size)
        assertTrue(txRepo.updated.isEmpty())
    }

    @Test
    fun `loan given interest without link updates only the movement`() {
        debtRepo.debt = debtRepo.debt.copy(kind = SimpleDebtKind.GIVEN)
        val edited = debtTx(SimpleDebtTransactionType.INTEREST, linkedId = null)
            .copy(amount = 5_00L, date = millisOf(LocalDate.of(2026, 2, 2)))
        run(edited)
        assertEquals(listOf(edited), debtRepo.updated)
        assertTrue(txRepo.updated.isEmpty())
    }

    @Test
    fun `loan given interest with blank description falls back to creation text`() {
        debtRepo.debt = debtRepo.debt.copy(kind = SimpleDebtKind.GIVEN)
        run(debtTx(SimpleDebtTransactionType.INTEREST, linkedId = null).copy(description = null))
        assertEquals("Interés préstamo otorgado", debtRepo.updated.single().description)
    }

    @Test
    fun `amount date and description are synced to the linked transaction`() {
        txRepo.stored[50] = linked
        run(
            debtTx().copy(
                amount = 250_00L,
                date = millisOf(LocalDate.of(2026, 3, 10)),
                description = "New description"
            )
        )
        val result = txRepo.stored[50]!!
        assertEquals(250_00L, result.amount)
        assertEquals(LocalDate.of(2026, 3, 10), result.date)
        assertEquals("New description", result.description)
    }

    @Test
    fun `date uses the system zone day, not UTC`() {
        val previous = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Bogota"))
        try {
            txRepo.stored[50] = linked
            val lateEvening = LocalDate.of(2026, 3, 10).atTime(23, 30)
                .atZone(ZoneId.of("America/Bogota")).toInstant().toEpochMilli()
            run(debtTx().copy(date = lateEvening))
            // 23:30 Bogota is already Mar 11 in UTC; the stored day must stay Mar 10.
            assertEquals(LocalDate.of(2026, 3, 10), txRepo.stored[50]!!.date)
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    @Test
    fun `deposit account is synced and destination is left untouched`() {
        txRepo.stored[50] = linked
        run(debtTx().copy(depositAccountId = 99, description = "x"))
        val result = txRepo.stored[50]!!
        assertEquals(99L, result.depositAccountId)
        assertEquals(10L, result.destinationAccountId)
        assertEquals(linked.type, result.type)
    }

    @Test
    fun `interest never touches the linked deposit account`() {
        txRepo.stored[50] = linked.copy(depositAccountId = 2)
        run(debtTx(SimpleDebtTransactionType.INTEREST).copy(depositAccountId = 99, amount = 7_00L))
        val result = txRepo.stored[50]!!
        assertEquals(2L, result.depositAccountId)
        assertEquals(7_00L, result.amount)
    }

    @Test
    fun `null deposit on a deposit-bearing type keeps the linked deposit account`() {
        txRepo.stored[50] = linked.copy(depositAccountId = 2)
        run(debtTx(SimpleDebtTransactionType.PAYMENT).copy(depositAccountId = null))
        assertEquals(2L, txRepo.stored[50]!!.depositAccountId)
    }

    // ---- blank description falls back to the same text used on creation ----

    private fun blankFallback(type: SimpleDebtTransactionType, kind: SimpleDebtKind): String? {
        debtRepo.debt = debtRepo.debt.copy(kind = kind)
        txRepo.stored[50] = linked
        run(debtTx(type).copy(description = null))
        assertEquals(txRepo.stored[50]!!.description, debtRepo.updated.single().description)
        return txRepo.stored[50]!!.description
    }

    @Test
    fun `payment blank description uses creation fallback`() =
        assertEquals("Pago préstamo: Banco", blankFallback(SimpleDebtTransactionType.PAYMENT, SimpleDebtKind.RECEIVED))

    @Test
    fun `debt interest blank description uses creation fallback`() =
        assertEquals("Interés préstamo", blankFallback(SimpleDebtTransactionType.INTEREST, SimpleDebtKind.RECEIVED))

    @Test
    fun `loan received blank description uses creation fallback`() =
        assertEquals("Préstamo recibido: Banco", blankFallback(SimpleDebtTransactionType.LOAN_RECEIVED, SimpleDebtKind.RECEIVED))

    @Test
    fun `loan given blank description uses creation fallback`() =
        assertEquals("Préstamo otorgado: Banco", blankFallback(SimpleDebtTransactionType.LOAN_GIVEN, SimpleDebtKind.GIVEN))

    @Test
    fun `collection blank description uses creation fallback`() =
        assertEquals("Cobro préstamo: Banco", blankFallback(SimpleDebtTransactionType.COLLECTION, SimpleDebtKind.GIVEN))

    @Test
    fun `unknown debt keeps the linked description when blank`() {
        debtRepo.missing = true
        txRepo.stored[50] = linked
        run(debtTx().copy(description = null))
        assertEquals("Old description", txRepo.stored[50]!!.description)
    }
}

private class FakeSimpleDebtRepository : SimpleDebtRepository {
    val updated = mutableListOf<SimpleDebtTransaction>()
    var missing = false
    var debt = SimpleDebt(
        id = 3, userId = 1, name = "Banco", description = null,
        createdAt = 0L, isActive = true, kind = SimpleDebtKind.RECEIVED
    )

    override fun getById(id: Long): Flow<SimpleDebt?> = flowOf(if (missing) null else debt)
    override suspend fun updateTransaction(tx: SimpleDebtTransaction) {
        updated += tx
    }

    override fun getActive(userId: Long, kind: SimpleDebtKind): Flow<List<SimpleDebt>> = TODO()
    override suspend fun create(debt: SimpleDebt): Long = TODO()
    override suspend fun update(debt: SimpleDebt) = TODO()
    override suspend fun delete(debt: SimpleDebt) = TODO()
    override fun getTransactions(debtId: Long): Flow<List<SimpleDebtTransaction>> = TODO()
    override fun getCurrentDebt(debtId: Long): Flow<Long> = TODO()
    override suspend fun insertTransaction(tx: SimpleDebtTransaction): Long = TODO()
    override suspend fun deleteTransaction(tx: SimpleDebtTransaction) = TODO()
    override suspend fun hasTransactions(debtId: Long): Boolean = TODO()
    override suspend fun getTransactionByLinkedId(linkedTransactionId: Long): SimpleDebtTransaction? = TODO()
    override fun getAllLinkedTransactionIds(): Flow<Set<Long>> = TODO()
    override fun getLinkedTransactionIdsByKind(kind: SimpleDebtKind): Flow<Set<Long>> = TODO()
}

private class FakeTransactionRepository : TransactionRepository {
    val stored = mutableMapOf<Long, Transaction>()
    val updated = mutableListOf<Transaction>()

    override suspend fun getById(id: Long): Transaction? = stored[id]
    override suspend fun update(transaction: Transaction) {
        updated += transaction
        stored[transaction.id] = transaction
    }

    override fun getByUser(userId: Long): Flow<List<Transaction>> = TODO()
    override suspend fun insert(transaction: Transaction): Long = TODO()
    override suspend fun delete(transaction: Transaction) = TODO()
    override suspend fun insertTransfer(
        userId: Long, fromAccountId: Long, toAccountId: Long,
        amount: Long, date: LocalDate, description: String?
    ) = TODO()
    override suspend fun deleteTransfer(transferGroupId: String) = TODO()
    override fun getDepositAccountBalance(depositAccountId: Long): Flow<Long> = TODO()
    override fun getExpenseTotalsByDestination(
        userId: Long, startDay: Long, endDay: Long
    ): Flow<List<AccountTotal>> = TODO()
    override fun getStatementForAccount(
        depositAccountId: Long, startDay: Long, endDay: Long
    ): Flow<List<Transaction>> = TODO()
    override fun getByDestinationAccount(
        destinationAccountId: Long, startDay: Long, endDay: Long
    ): Flow<List<Transaction>> = TODO()
    override suspend fun getOpeningBalance(depositAccountId: Long, beforeDay: LocalDate): Long = TODO()
    override suspend fun getPeriodIncome(depositAccountId: Long, startDay: LocalDate, endDay: LocalDate): Long = TODO()
    override suspend fun getPeriodExpense(depositAccountId: Long, startDay: LocalDate, endDay: LocalDate): Long = TODO()
    override suspend fun getNonTransferTransactions(
        userId: Long, startDay: LocalDate, endDay: LocalDate
    ): List<Transaction> = TODO()
    override suspend fun getTotalInvestedInAccount(accountId: Long): Long = TODO()
    override fun getByDestinationAccountAll(destinationAccountId: Long): Flow<List<Transaction>> = TODO()
    override fun getByParentInvestmentAccount(
        parentAccountId: Long, startDay: Long, endDay: Long
    ): Flow<List<Transaction>> = TODO()
    override fun getTotalExpensesForAccountFlow(accountId: Long): Flow<Long> = TODO()
    override fun getAllByDepositAccount(depositAccountId: Long): Flow<List<Transaction>> = TODO()
    override suspend fun hasTransactions(accountId: Long): Boolean = TODO()
    override suspend fun deleteAllByDestinationAccount(accountId: Long) = TODO()
    override suspend fun deleteAllByAccountOrParentId(accountId: Long) = TODO()
    override fun getUserIncome(userId: Long, startDay: Long, endDay: Long): Flow<Long> = TODO()
    override fun getUserExpenses(userId: Long, startDay: Long, endDay: Long): Flow<Long> = TODO()
}
