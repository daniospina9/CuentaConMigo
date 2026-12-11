package com.example.cuentaconmigo.features.transactions.transfer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.cuentaconmigo.core.ui.PastDateField
import com.example.cuentaconmigo.core.util.filterAmountInput
import com.example.cuentaconmigo.domain.model.DepositAccount

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferScreen(
    onSaved: () -> Unit,
    onNavigateBack: () -> Unit,
    viewModel: TransferViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(state.isSaved) {
        if (state.isSaved) onSaved()
    }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let {
            try {
                snackbarHostState.showSnackbar(it)
            } finally {
                // Also runs if the screen leaves composition, so the error is not replayed on return.
                viewModel.clearError()
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Transferencia entre cuentas") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            DepositAccountDropdown(
                label = "Cuenta origen *",
                accounts = state.depositAccounts,
                selected = state.fromAccount,
                isError = state.fromError,
                errorText = "Selecciona la cuenta origen",
                onSelect = { viewModel.setFromAccount(it) }
            )

            DepositAccountDropdown(
                label = "Cuenta destino *",
                accounts = state.depositAccounts,
                selected = state.toAccount,
                isError = state.toError || state.sameAccountError,
                errorText = if (state.sameAccountError) "Origen y destino deben ser diferentes"
                            else "Selecciona la cuenta destino",
                onSelect = { viewModel.setToAccount(it) }
            )

            var amountTfv by remember { mutableStateOf(TextFieldValue(state.amountText)) }
            LaunchedEffect(state.amountText) {
                if (amountTfv.text != state.amountText)
                    amountTfv = TextFieldValue(state.amountText, TextRange(state.amountText.length))
            }
            OutlinedTextField(
                value = amountTfv,
                onValueChange = { new ->
                    amountTfv = filterAmountInput(amountTfv, new)
                    viewModel.setAmount(amountTfv.text)
                },
                label = { Text("Monto (COP) *") },
                isError = state.amountError,
                supportingText = { if (state.amountError) Text("Ingresa un monto válido") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            PastDateField(
                date = state.date,
                onDateChange = { viewModel.setDate(it) },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = state.description,
                onValueChange = { viewModel.setDescription(it) },
                label = { Text("Descripción (opcional)") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 2
            )

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = { viewModel.submit() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Transferir")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DepositAccountDropdown(
    label: String,
    accounts: List<DepositAccount>,
    selected: DepositAccount?,
    isError: Boolean,
    errorText: String,
    onSelect: (DepositAccount) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected?.name ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            isError = isError,
            supportingText = { if (isError) Text(errorText) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            accounts.forEach { account ->
                DropdownMenuItem(
                    text = { Text(account.name) },
                    onClick = { onSelect(account); expanded = false }
                )
            }
        }
    }
}
