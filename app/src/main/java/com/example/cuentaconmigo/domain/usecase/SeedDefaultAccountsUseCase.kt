package com.example.cuentaconmigo.domain.usecase

import com.example.cuentaconmigo.domain.model.AccountType
import com.example.cuentaconmigo.domain.model.DestinationAccount
import com.example.cuentaconmigo.domain.repository.DestinationAccountRepository
import javax.inject.Inject

class SeedDefaultAccountsUseCase @Inject constructor(
    private val destinationAccountRepository: DestinationAccountRepository
) {
    suspend operator fun invoke(userId: Long) {
        // Starter accounts are regular (editable/deletable). isDefault is reserved for system
        // accounts such as "Pago de Intereses", which are created on demand when first needed.
        val defaults = listOf(
            DestinationAccount(0, userId, "Necesidades Básicas", AccountType.EXPENSE, isDefault = false),
            DestinationAccount(0, userId, "Viajes",              AccountType.EXPENSE, isDefault = false),
            DestinationAccount(0, userId, "Comida",              AccountType.EXPENSE, isDefault = false)
        )
        destinationAccountRepository.insertAll(defaults)
    }
}
