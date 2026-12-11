package com.example.cuentaconmigo.domain.usecase

import com.example.cuentaconmigo.domain.model.AccountType
import com.example.cuentaconmigo.domain.model.DestinationAccount
import com.example.cuentaconmigo.domain.repository.DestinationAccountRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SeedDefaultAccountsUseCaseTest {

    @Test
    fun `seeds three editable expense accounts for the user`() {
        val inserted = mutableListOf<DestinationAccount>()
        val repo = fakeOf<DestinationAccountRepository>(mapOf(
            "insertAll" to { args ->
                @Suppress("UNCHECKED_CAST")
                inserted += args[0] as List<DestinationAccount>
                Unit
            }
        ))

        runBlocking { SeedDefaultAccountsUseCase(repo)(userId = 9) }

        assertEquals(listOf("Necesidades Básicas", "Viajes", "Comida"), inserted.map { it.name })
        assertEquals(setOf(AccountType.EXPENSE), inserted.map { it.type }.toSet())
        assertEquals(setOf(9L), inserted.map { it.userId }.toSet())
        assertFalse(inserted.any { it.isDefault })
    }
}
