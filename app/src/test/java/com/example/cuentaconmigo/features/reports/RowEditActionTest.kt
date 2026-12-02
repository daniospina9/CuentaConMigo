package com.example.cuentaconmigo.features.reports

import org.junit.Assert.assertEquals
import org.junit.Test

class RowEditActionTest {

    @Test
    fun `extract rows are never editable even if flagged as card or debt`() {
        assertEquals(
            RowEditAction.NONE,
            rowEditAction(fromExtract = true, fromTcPurchase = true, fromSimpleDebt = true)
        )
    }

    @Test
    fun `card purchase edits the card movement`() {
        assertEquals(
            RowEditAction.CARD_TX,
            rowEditAction(fromExtract = false, fromTcPurchase = true, fromSimpleDebt = false)
        )
    }

    @Test
    fun `debt linked row edits the debt movement`() {
        assertEquals(
            RowEditAction.DEBT_TX,
            rowEditAction(fromExtract = false, fromTcPurchase = false, fromSimpleDebt = true)
        )
    }

    @Test
    fun `plain row opens the transaction form`() {
        assertEquals(
            RowEditAction.FORM,
            rowEditAction(fromExtract = false, fromTcPurchase = false, fromSimpleDebt = false)
        )
    }
}
