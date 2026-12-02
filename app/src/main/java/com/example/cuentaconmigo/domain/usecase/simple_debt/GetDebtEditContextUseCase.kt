package com.example.cuentaconmigo.domain.usecase.simple_debt

import com.example.cuentaconmigo.domain.model.SimpleDebtTransaction
import com.example.cuentaconmigo.domain.repository.SimpleDebtRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** A debt movement together with the current balance of its debt (needed for the negative-balance warning). */
data class DebtEditContext(val tx: SimpleDebtTransaction, val currentBalance: Long)

/** Resolves the debt movement behind a general Transaction (by linked id) plus its debt's balance. */
class GetDebtEditContextUseCase @Inject constructor(
    private val repository: SimpleDebtRepository
) {
    suspend operator fun invoke(linkedTransactionId: Long): DebtEditContext? {
        val tx = repository.getTransactionByLinkedId(linkedTransactionId) ?: return null
        return DebtEditContext(tx, repository.getCurrentDebt(tx.debtId).first())
    }
}
