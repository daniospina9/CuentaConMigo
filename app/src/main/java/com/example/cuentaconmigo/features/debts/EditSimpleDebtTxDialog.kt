package com.example.cuentaconmigo.features.debts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.cuentaconmigo.core.ui.PastDateField
import com.example.cuentaconmigo.core.util.filterAmountInput
import com.example.cuentaconmigo.core.util.parseToCentavos
import com.example.cuentaconmigo.core.util.toZoneMillis
import com.example.cuentaconmigo.domain.model.DepositAccount
import com.example.cuentaconmigo.domain.model.SimpleDebtTransaction
import com.example.cuentaconmigo.domain.model.SimpleDebtTransactionType
import com.example.cuentaconmigo.domain.usecase.simple_debt.hasDepositAccount
import java.time.Instant
import java.time.ZoneId

/** Edit dialog shared by the loan / debt detail screens and the account transaction lists. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditSimpleDebtTxDialog(
    tx: SimpleDebtTransaction,
    depositAccounts: List<DepositAccount>,
    onConfirm: (SimpleDebtTransaction) -> Unit,
    onDismiss: () -> Unit
) {
    val initialAmount = remember(tx.id) {
        val raw = tx.amount
        val pesos = raw / 100
        val centavos = raw % 100
        if (centavos == 0L) pesos.toString()
        else "$pesos,${centavos.toString().padStart(2, '0')}"
    }
    var amountTfv by remember(tx.id) { mutableStateOf(TextFieldValue(initialAmount)) }
    val originalDate = remember(tx.id) {
        Instant.ofEpochMilli(tx.date).atZone(ZoneId.systemDefault()).toLocalDate()
    }
    var date by remember(tx.id) { mutableStateOf(originalDate) }
    var description by remember(tx.id) { mutableStateOf(tx.description ?: "") }
    var depositAccountId by remember(tx.id) { mutableStateOf(tx.depositAccountId) }

    val label = when (tx.type) {
        SimpleDebtTransactionType.LOAN_GIVEN -> "Editar préstamo"
        SimpleDebtTransactionType.LOAN_RECEIVED -> "Editar desembolso"
        SimpleDebtTransactionType.PAYMENT -> "Editar pago"
        SimpleDebtTransactionType.COLLECTION -> "Editar cobro"
        SimpleDebtTransactionType.INTEREST -> "Editar interés"
    }

    val amount = amountTfv.text.parseToCentavos() ?: 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = amountTfv,
                    onValueChange = { new -> amountTfv = filterAmountInput(amountTfv, new) },
                    label = { Text("Monto") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                PastDateField(date = date, onDateChange = { date = it })
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descripción (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (tx.type.hasDepositAccount()) {
                    DepositAccountDropdown(
                        accounts = depositAccounts,
                        selectedId = depositAccountId,
                        onSelected = { depositAccountId = it }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        tx.copy(
                            amount = amount,
                            // Keep the stored instant untouched unless the user picked another day.
                            date = if (date == originalDate) tx.date else date.toZoneMillis(),
                            description = description.ifBlank { null },
                            depositAccountId = if (tx.type.hasDepositAccount()) depositAccountId else tx.depositAccountId
                        )
                    )
                },
                enabled = amount > 0
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
