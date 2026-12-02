package com.example.cuentaconmigo.features.debts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.cuentaconmigo.domain.model.DepositAccount
import com.example.cuentaconmigo.domain.model.SimpleDebtTransaction
import com.example.cuentaconmigo.domain.usecase.simple_debt.DebtEditContext
import com.example.cuentaconmigo.domain.usecase.simple_debt.projectBalanceAfterDelete
import com.example.cuentaconmigo.domain.usecase.simple_debt.projectBalanceAfterEdit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Edit / delete of loan and debt movements reached from a general Transaction list.
 * Mirrors the debt detail screens: same dialog, and a warn-and-allow flow when the
 * change leaves the debt balance below zero. The balance is loaded when the action starts.
 */
class LinkedDebtActions(
    private val scope: CoroutineScope,
    private val getContext: suspend (linkedTransactionId: Long) -> DebtEditContext?,
    private val updateDebtTx: suspend (SimpleDebtTransaction) -> Unit,
    private val onError: (String) -> Unit
) {
    data class NegativeEdit(val updated: SimpleDebtTransaction, val projectedBalance: Long)

    private val _editing = MutableStateFlow<DebtEditContext?>(null)
    val editing: StateFlow<DebtEditContext?> = _editing.asStateFlow()

    private val _negativeEdit = MutableStateFlow<NegativeEdit?>(null)
    val negativeEdit: StateFlow<NegativeEdit?> = _negativeEdit.asStateFlow()

    private val _negativeDeleteBalance = MutableStateFlow<Long?>(null)
    val negativeDeleteBalance: StateFlow<Long?> = _negativeDeleteBalance.asStateFlow()
    private var proceedDelete: (() -> Unit)? = null

    // One in-flight load per operation: a new request cancels the previous one (latest tap wins).
    private var editJob: Job? = null
    private var deleteJob: Job? = null

    fun requestEdit(linkedTransactionId: Long) {
        editJob?.cancel()
        editJob = scope.launch {
            runCatching { getContext(linkedTransactionId) }
                .onSuccess { ctx ->
                    if (ctx == null) onError("Este movimiento no se puede editar desde aquí")
                    else _editing.value = ctx
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    onError(it.message ?: "No se pudo abrir el movimiento")
                }
        }
    }

    fun cancelEdit() { _editing.value = null }

    fun submitEdit(updated: SimpleDebtTransaction) {
        val ctx = _editing.value ?: return
        _editing.value = null
        val projected = projectBalanceAfterEdit(ctx.currentBalance, ctx.tx, updated)
        if (projected < 0) _negativeEdit.value = NegativeEdit(updated, projected) else save(updated)
    }

    fun confirmNegativeEdit() {
        val pending = _negativeEdit.value ?: return
        _negativeEdit.value = null
        save(pending.updated)
    }

    fun cancelNegativeEdit() { _negativeEdit.value = null }

    private fun save(updated: SimpleDebtTransaction) {
        scope.launch {
            runCatching { updateDebtTx(updated) }
                .onFailure { onError(it.message ?: "No se pudo guardar el cambio") }
        }
    }

    /** Runs [proceed] right away, or after the user accepts the negative-balance warning. */
    fun guardDelete(linkedTransactionId: Long, proceed: () -> Unit) {
        deleteJob?.cancel()
        deleteJob = scope.launch {
            // A null context means "not debt-linked" (delete as usual); a load error fails closed.
            val ctx = try {
                getContext(linkedTransactionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e.message ?: "No se pudo verificar el saldo de la deuda")
                return@launch
            }
            val projected = ctx?.let { projectBalanceAfterDelete(it.currentBalance, it.tx) }
            if (projected != null && projected < 0) {
                proceedDelete = proceed
                _negativeDeleteBalance.value = projected
            } else {
                proceed()
            }
        }
    }

    fun confirmNegativeDelete() {
        val proceed = proceedDelete
        proceedDelete = null
        _negativeDeleteBalance.value = null
        proceed?.invoke()
    }

    fun cancelNegativeDelete() {
        proceedDelete = null
        _negativeDeleteBalance.value = null
    }
}

/** Dialogs driven by [LinkedDebtActions]: edit form, negative-balance warnings for edit and delete. */
@Composable
internal fun LinkedDebtDialogs(actions: LinkedDebtActions, depositAccounts: List<DepositAccount>) {
    val editing by actions.editing.collectAsState()
    val negativeEdit by actions.negativeEdit.collectAsState()
    val negativeDeleteBalance by actions.negativeDeleteBalance.collectAsState()

    editing?.let { ctx ->
        EditSimpleDebtTxDialog(
            tx = ctx.tx,
            depositAccounts = depositAccounts,
            onConfirm = { actions.submitEdit(it) },
            onDismiss = { actions.cancelEdit() }
        )
    }
    negativeEdit?.let {
        NegativeBalanceDialog(
            projectedBalance = it.projectedBalance,
            confirmLabel = "Guardar de todos modos",
            onConfirm = { actions.confirmNegativeEdit() },
            onDismiss = { actions.cancelNegativeEdit() }
        )
    }
    negativeDeleteBalance?.let {
        NegativeBalanceDialog(
            projectedBalance = it,
            confirmLabel = "Eliminar de todos modos",
            onConfirm = { actions.confirmNegativeDelete() },
            onDismiss = { actions.cancelNegativeDelete() }
        )
    }
}
