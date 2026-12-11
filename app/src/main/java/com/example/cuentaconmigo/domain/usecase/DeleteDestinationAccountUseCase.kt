package com.example.cuentaconmigo.domain.usecase

import com.example.cuentaconmigo.domain.model.DestinationAccount
import com.example.cuentaconmigo.domain.repository.DestinationAccountRepository
import com.example.cuentaconmigo.domain.repository.InvestmentFluctuationRepository
import com.example.cuentaconmigo.domain.repository.SavingsMovementRepository
import com.example.cuentaconmigo.domain.repository.TransactionRepository
import javax.inject.Inject

class DeleteDestinationAccountUseCase @Inject constructor(
    private val repository: DestinationAccountRepository,
    private val transactionRepository: TransactionRepository,
    private val investmentFluctuationRepository: InvestmentFluctuationRepository,
    private val savingsMovementRepository: SavingsMovementRepository
) {
    suspend operator fun invoke(account: DestinationAccount): Result<Unit> = runCatching {
        require(!account.isDefault) { "No se pueden eliminar las cuentas por defecto" }
        if (account.parentAccountId == null) {
            require(!repository.hasSubAccounts(account.id)) {
                "No se puede eliminar \"${account.name}\" porque tiene subcuentas. Elimínalas primero."
            }
        }
        require(!transactionRepository.hasTransactions(account.id)) {
            "No se puede eliminar \"${account.name}\" porque tiene transacciones registradas."
        }
        // These tables reference the account with ON DELETE RESTRICT; check up front so the user
        // gets a friendly message instead of a SQLiteConstraintException.
        require(
            !investmentFluctuationRepository.hasFluctuations(account.id) &&
                !savingsMovementRepository.hasMovements(account.id)
        ) {
            "No se puede eliminar \"${account.name}\" porque tiene movimientos registrados."
        }
        repository.delete(account).getOrThrow()
    }
}