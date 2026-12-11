package com.example.cuentaconmigo.core.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultAccountsUnlockMigrationTest {

    private val sql = AppDatabase.UNLOCK_SEEDED_ACCOUNTS_SQL

    @Test
    fun `targets destination_accounts isDefault`() {
        assertTrue(sql.startsWith("UPDATE destination_accounts SET isDefault = 0 WHERE isDefault = 1"))
    }

    @Test
    fun `unlocks the five old seeded accounts`() {
        listOf(
            "Necesidades Básicas",
            "Juegos y Diversión",
            "Ahorros a Largo Plazo para gastar",
            "Donativos",
            "Inversiones"
        ).forEach { assertTrue("missing $it", sql.contains("'$it'")) }
    }

    @Test
    fun `keeps system accounts locked`() {
        assertFalse(sql.contains("Pago de Intereses"))
        assertFalse(sql.contains("Préstamos Otorgados"))
    }

    @Test
    fun `schema version is 19`() {
        assertEquals(19, AppDatabase.SCHEMA_VERSION)
    }
}
