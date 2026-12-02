package com.example.cuentaconmigo.features.reports

/** What editing a row of the account transaction list does. */
enum class RowEditAction { NONE, CARD_TX, DEBT_TX, FORM }

fun rowEditAction(fromExtract: Boolean, fromTcPurchase: Boolean, fromSimpleDebt: Boolean): RowEditAction = when {
    fromExtract -> RowEditAction.NONE
    fromTcPurchase -> RowEditAction.CARD_TX
    fromSimpleDebt -> RowEditAction.DEBT_TX
    else -> RowEditAction.FORM
}
