package com.example.cuentaconmigo.domain.usecase.simple_debt

import com.example.cuentaconmigo.domain.model.SimpleDebt
import com.example.cuentaconmigo.domain.model.SimpleDebtKind
import com.example.cuentaconmigo.domain.model.SimpleDebtTransaction
import com.example.cuentaconmigo.domain.model.SimpleDebtTransactionType
import com.example.cuentaconmigo.domain.repository.SimpleDebtRepository
import com.example.cuentaconmigo.domain.repository.TransactionRepository
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/**
 * Updates a loan / simple debt movement and keeps its linked general Transaction in sync
 * (amount, day, description and, for types that have one, deposit account).
 * Destination is not touched.
 * A blank description falls back to the same text used when the movement was registered.
 */
class UpdateSimpleDebtTransactionUseCase @Inject constructor(
    private val debtRepository: SimpleDebtRepository,
    private val transactionRepository: TransactionRepository
) {
    suspend operator fun invoke(tx: SimpleDebtTransaction) {
        val debt = debtRepository.getById(tx.debtId).first()
        val description = tx.description?.ifBlank { null }
        val effectiveDescription = description ?: debt?.let { fallbackDescription(tx.type, it) }

        debtRepository.updateTransaction(tx.copy(description = effectiveDescription))

        if (tx.linkedTransactionId != null) {
            val linked = transactionRepository.getById(tx.linkedTransactionId)
            if (linked != null) {
                transactionRepository.update(
                    linked.copy(
                        amount = tx.amount,
                        date = Instant.ofEpochMilli(tx.date).atZone(ZoneId.systemDefault()).toLocalDate(),
                        description = effectiveDescription ?: linked.description,
                        depositAccountId = if (tx.type.hasDepositAccount()) {
                            tx.depositAccountId ?: linked.depositAccountId
                        } else {
                            linked.depositAccountId
                        }
                    )
                )
            }
        }
    }

    // Mirrors the fallbacks of the Register*UseCase classes.
    private fun fallbackDescription(type: SimpleDebtTransactionType, debt: SimpleDebt): String = when (type) {
        SimpleDebtTransactionType.PAYMENT -> "Pago préstamo: ${debt.name}"
        SimpleDebtTransactionType.LOAN_RECEIVED -> "Préstamo recibido: ${debt.name}"
        SimpleDebtTransactionType.LOAN_GIVEN -> "Préstamo otorgado: ${debt.name}"
        SimpleDebtTransactionType.COLLECTION -> "Cobro préstamo: ${debt.name}"
        SimpleDebtTransactionType.INTEREST ->
            if (debt.kind == SimpleDebtKind.GIVEN) "Interés préstamo otorgado" else "Interés préstamo"
    }
}
