package com.example.cuentaconmigo.features.reports

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.cuentaconmigo.core.ui.MovementSearchField
import com.example.cuentaconmigo.core.util.toCopString
import com.example.cuentaconmigo.domain.model.Transaction
import com.example.cuentaconmigo.domain.model.TransactionType
import com.example.cuentaconmigo.features.debts.EditCreditCardTxDialog
import com.example.cuentaconmigo.features.debts.LinkedDebtDialogs
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountTransactionsScreen(
    accountName: String,
    onNavigateBack: () -> Unit,
    onNavigateToEdit: (Transaction) -> Unit,
    viewModel: AccountTransactionsViewModel = hiltViewModel()
) {
    val transactions by viewModel.transactions.collectAsState()
    val hasAnyTransactions by viewModel.hasAnyTransactions.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val showDeleteConfirm by viewModel.showDeleteConfirm.collectAsState()
    val extractProtectedIds by viewModel.extractProtectedIds.collectAsState()
    val tcPurchaseLinkedIds by viewModel.tcPurchaseLinkedIds.collectAsState()
    val simpleDebtLinkedIds by viewModel.simpleDebtLinkedIds.collectAsState()
    val loanGivenLinkedIds by viewModel.loanGivenLinkedIds.collectAsState()
    val formatter = remember { DateTimeFormatter.ofPattern("dd MMM yyyy", Locale("es", "CO")) }
    val cardTxEdit by viewModel.cardTxEdit.collectAsState()
    val destinationAccounts by viewModel.destinationAccounts.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val depositAccounts by viewModel.depositAccounts.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            try {
                snackbarHostState.showSnackbar(it)
            } finally {
                // Also runs if the screen leaves composition, so the error is not replayed on return.
                viewModel.clearError()
            }
        }
    }

    LinkedDebtDialogs(viewModel.debtActions, depositAccounts)

    cardTxEdit?.let { edit ->
        EditCreditCardTxDialog(
            tx = edit.tx,
            destinationAccounts = destinationAccounts,
            depositAccounts = emptyList(),
            tem = edit.tem,
            onConfirm = { updated -> viewModel.updateCardTransaction(updated) },
            onDismiss = { viewModel.cancelCardTxEdit() }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.cancelDelete() },
            title = { Text("Eliminar transacción") },
            text = { Text("¿Seguro que quieres eliminar esta transacción? Esta acción no se puede deshacer.") },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.confirmDelete() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cancelDelete() }) { Text("Cancelar") }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(accountName) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { padding ->
        if (!hasAnyTransactions) {
            Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("Sin movimientos en el período seleccionado")
            }
        } else Column(Modifier.fillMaxSize().padding(padding)) {
            MovementSearchField(query = searchQuery, onQueryChange = viewModel::onSearchQueryChange)
            if (transactions.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Sin resultados para la búsqueda")
                }
            } else LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(transactions, key = { it.id }) { tx ->
                    val fromExtract = tx.id in extractProtectedIds
                    val fromTcPurchase = tx.id in tcPurchaseLinkedIds
                    val fromSimpleDebt = tx.id in simpleDebtLinkedIds
                    val fromLoanGiven = tx.id in loanGivenLinkedIds
                    TransactionListItem(
                        tx = tx,
                        formatter = formatter,
                        fromExtract = fromExtract,
                        fromTcPurchase = fromTcPurchase,
                        fromSimpleDebt = fromSimpleDebt,
                        fromLoanGiven = fromLoanGiven,
                        onEdit = when (rowEditAction(fromExtract, fromTcPurchase, fromSimpleDebt)) {
                            RowEditAction.NONE -> null
                            RowEditAction.CARD_TX -> ({ viewModel.requestCardTxEdit(tx) })
                            RowEditAction.DEBT_TX -> ({ viewModel.debtActions.requestEdit(tx.id) })
                            RowEditAction.FORM -> ({ onNavigateToEdit(tx) })
                        },
                        onDelete = if (fromExtract) null else ({ viewModel.requestDelete(tx) })
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TransactionListItem(
    tx: Transaction,
    formatter: DateTimeFormatter,
    fromExtract: Boolean = false,
    fromTcPurchase: Boolean = false,
    fromSimpleDebt: Boolean = false,
    fromLoanGiven: Boolean = false,
    categoryLabel: String? = null,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val amountColor = if (tx.type == TransactionType.INCOME)
        MaterialTheme.colorScheme.primary
    else
        MaterialTheme.colorScheme.error

    Box(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            modifier = Modifier.combinedClickable(
                onClick = {},
                onLongClick = { if (onEdit != null || onDelete != null) menuExpanded = true }
            ),
            headlineContent = { Text(tx.description ?: "Sin descripción") },
            supportingContent = {
                val sourceTag = transactionSourceTag(fromExtract, fromTcPurchase, fromSimpleDebt, fromLoanGiven)
                    ?.let { " · $it" } ?: ""
                val categoryTag = categoryLabel?.let { " · $it" } ?: ""
                Text(tx.date.format(formatter) + sourceTag + categoryTag)
            },
            trailingContent = {
                Text(
                    tx.amount.toCopString(),
                    color = amountColor,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        )
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            if (onEdit != null) {
                DropdownMenuItem(
                    text = { Text("Editar") },
                    onClick = { menuExpanded = false; onEdit() }
                )
            }
            if (onDelete != null) {
                DropdownMenuItem(
                    text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) },
                    onClick = { menuExpanded = false; onDelete() }
                )
            }
        }
    }
}

/** Source label shown next to the date in a movement row; also searchable. */
internal fun transactionSourceTag(
    fromExtract: Boolean,
    fromTcPurchase: Boolean,
    fromSimpleDebt: Boolean,
    fromLoanGiven: Boolean
): String? = when {
    fromExtract -> "Extracto TC"
    fromTcPurchase -> "Tarjeta de crédito"
    fromLoanGiven -> "Préstamo otorgado"
    fromSimpleDebt -> "Préstamo recibido"
    else -> null
}
