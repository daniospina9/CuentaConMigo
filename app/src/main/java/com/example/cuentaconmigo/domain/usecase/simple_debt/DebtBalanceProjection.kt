package com.example.cuentaconmigo.domain.usecase.simple_debt

import com.example.cuentaconmigo.domain.model.SimpleDebtTransaction
import com.example.cuentaconmigo.domain.model.SimpleDebtTransactionType

/** Movement types that move money through a deposit account (INTEREST does not). */
fun SimpleDebtTransactionType.hasDepositAccount(): Boolean = when (this) {
    SimpleDebtTransactionType.PAYMENT,
    SimpleDebtTransactionType.LOAN_RECEIVED,
    SimpleDebtTransactionType.LOAN_GIVEN,
    SimpleDebtTransactionType.COLLECTION -> true
    SimpleDebtTransactionType.INTEREST -> false
}

/** Contribution of a movement to the balance; mirrors SimpleDebtTransactionDao.getCurrentDebt. */
private fun SimpleDebtTransaction.signedAmount(): Long = when (type) {
    SimpleDebtTransactionType.LOAN_RECEIVED,
    SimpleDebtTransactionType.LOAN_GIVEN,
    SimpleDebtTransactionType.INTEREST -> amount
    SimpleDebtTransactionType.PAYMENT,
    SimpleDebtTransactionType.COLLECTION -> -amount
}

/** Balance after replacing [original] by [edited], starting from [currentBalance]. */
fun projectBalanceAfterEdit(
    currentBalance: Long,
    original: SimpleDebtTransaction,
    edited: SimpleDebtTransaction
): Long = currentBalance - original.signedAmount() + edited.signedAmount()

/** Balance after removing [original], starting from [currentBalance]. */
fun projectBalanceAfterDelete(currentBalance: Long, original: SimpleDebtTransaction): Long =
    currentBalance - original.signedAmount()
