package com.example.cuentaconmigo.domain.usecase

import com.example.cuentaconmigo.domain.model.AccountType
import com.example.cuentaconmigo.domain.model.DestinationAccount
import com.example.cuentaconmigo.domain.repository.DestinationAccountRepository
import com.example.cuentaconmigo.domain.repository.InvestmentFluctuationRepository
import com.example.cuentaconmigo.domain.repository.SavingsMovementRepository
import com.example.cuentaconmigo.domain.repository.TransactionRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteDestinationAccountUseCaseTest {

    private val deleted = mutableListOf<DestinationAccount>()

    private fun account(isDefault: Boolean = false, parentId: Long? = null) = DestinationAccount(
        id = 5, userId = 1, name = "Viajes", type = AccountType.EXPENSE,
        isDefault = isDefault, parentAccountId = parentId
    )

    private fun useCase(
        hasSubAccounts: Boolean = false,
        hasTransactions: Boolean = false,
        hasFluctuations: Boolean = false,
        hasSavingsMovements: Boolean = false
    ) = DeleteDestinationAccountUseCase(
        repository = fakeOf<DestinationAccountRepository>(mapOf(
            "hasSubAccounts" to { _ -> hasSubAccounts },
            "delete" to { args -> deleted += args[0] as DestinationAccount
                Unit // suspend funs returning Result<T> expose the unboxed value on the JVM
            }
        )),
        transactionRepository = fakeOf<TransactionRepository>(mapOf(
            "hasTransactions" to { _ -> hasTransactions }
        )),
        investmentFluctuationRepository = fakeOf<InvestmentFluctuationRepository>(mapOf(
            "hasFluctuations" to { _ -> hasFluctuations }
        )),
        savingsMovementRepository = fakeOf<SavingsMovementRepository>(mapOf(
            "hasMovements" to { _ -> hasSavingsMovements }
        ))
    )

    private fun run(uc: DeleteDestinationAccountUseCase, acc: DestinationAccount) =
        runBlocking { uc(acc) }

    @Test
    fun `deletes a clean non-system account`() {
        val acc = account()
        val result = run(useCase(), acc)
        assertTrue(result.exceptionOrNull().toString(), result.isSuccess)
        assertEquals(listOf(acc), deleted)
    }

    @Test
    fun `rejects system accounts`() {
        val result = run(useCase(), account(isDefault = true))
        assertTrue(result.isFailure)
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun `rejects accounts with transactions`() {
        val result = run(useCase(hasTransactions = true), account())
        assertTrue(result.exceptionOrNull()!!.message!!.contains("transacciones"))
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun `rejects accounts with investment fluctuations with a friendly message`() {
        val result = run(useCase(hasFluctuations = true), account())
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("movimientos registrados"))
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun `rejects accounts with savings movements with a friendly message`() {
        val result = run(useCase(hasSavingsMovements = true), account(parentId = 2))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("movimientos registrados"))
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun `rejects parent accounts with sub-accounts`() {
        val result = run(useCase(hasSubAccounts = true), account())
        assertTrue(result.exceptionOrNull()!!.message!!.contains("subcuentas"))
        assertFalse(deleted.isNotEmpty())
    }
}
