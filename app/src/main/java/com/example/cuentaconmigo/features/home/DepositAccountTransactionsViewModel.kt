package com.example.cuentaconmigo.features.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cuentaconmigo.domain.model.DepositAccount
import com.example.cuentaconmigo.core.util.matchesSearchQuery
import com.example.cuentaconmigo.domain.model.Transaction
import com.example.cuentaconmigo.domain.model.TransactionType
import com.example.cuentaconmigo.domain.repository.AssetOperationRepository
import com.example.cuentaconmigo.domain.repository.DepositAccountRepository
import com.example.cuentaconmigo.domain.repository.DestinationAccountRepository
import com.example.cuentaconmigo.domain.repository.InvestmentFluctuationRepository
import com.example.cuentaconmigo.domain.repository.SavingsMovementRepository
import com.example.cuentaconmigo.domain.repository.SimpleDebtRepository
import com.example.cuentaconmigo.domain.repository.TransactionRepository
import com.example.cuentaconmigo.domain.usecase.DeleteTransactionUseCase
import com.example.cuentaconmigo.domain.usecase.simple_debt.GetDebtEditContextUseCase
import com.example.cuentaconmigo.domain.usecase.simple_debt.UpdateSimpleDebtTransactionUseCase
import com.example.cuentaconmigo.features.debts.LinkedDebtActions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DepositTransactionItem(
    val transaction: Transaction,
    val destinationName: String?,
    val isTransfer: Boolean,
    val isLinkedToSimpleDebt: Boolean
) {
    /** Label shown in the row's chip; also searchable. */
    val typeLabel: String
        get() = when {
            isTransfer -> "Transferencia"
            transaction.type == TransactionType.INCOME -> "Ingreso"
            else -> "Gasto"
        }
}

@HiltViewModel
class DepositAccountTransactionsViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val destinationAccountRepository: DestinationAccountRepository,
    private val investmentFluctuationRepository: InvestmentFluctuationRepository,
    private val assetOperationRepository: AssetOperationRepository,
    private val savingsMovementRepository: SavingsMovementRepository,
    private val simpleDebtRepository: SimpleDebtRepository,
    private val deleteTransactionUseCase: DeleteTransactionUseCase,
    private val depositAccountRepository: DepositAccountRepository,
    getDebtEditContextUseCase: GetDebtEditContextUseCase,
    updateSimpleDebtTransactionUseCase: UpdateSimpleDebtTransactionUseCase,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val userId: Long = checkNotNull(savedStateHandle["userId"])
    private val depositAccountId: Long = checkNotNull(savedStateHandle["depositAccountId"])

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    fun onSearchQueryChange(query: String) { _searchQuery.value = query }

    private val allItems: SharedFlow<List<DepositTransactionItem>> = combine(
        transactionRepository.getAllByDepositAccount(depositAccountId),
        destinationAccountRepository.getByUser(userId),
        simpleDebtRepository.getAllLinkedTransactionIds()
    ) { transactions, accounts, simpleDebtLinkedIds ->
        val nameById = accounts.associateBy({ it.id }, { it.name })
        transactions.map { tx ->
            DepositTransactionItem(
                transaction = tx,
                destinationName = tx.destinationAccountId?.let { nameById[it] },
                isTransfer = tx.transferGroupId != null,
                isLinkedToSimpleDebt = tx.id in simpleDebtLinkedIds
            )
        }
    }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    /** Whether the account has any movement at all, regardless of the active search. */
    val hasAnyItems: StateFlow<Boolean> = allItems.map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val items: StateFlow<List<DepositTransactionItem>> = combine(allItems, _searchQuery) { list, query ->
        list.filter {
            matchesSearchQuery(
                query, it.transaction.amount,
                it.transaction.description, it.destinationName, it.typeLabel
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun clearError() { _errorMessage.value = null }

    val debtActions = LinkedDebtActions(
        scope = viewModelScope,
        getContext = { getDebtEditContextUseCase(it) },
        updateDebtTx = { updateSimpleDebtTransactionUseCase(it) },
        onError = { _errorMessage.value = it }
    )

    val depositAccounts: StateFlow<List<DepositAccount>> =
        depositAccountRepository.getByUser(userId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var pendingDelete: DepositTransactionItem? = null

    private val _showDeleteConfirm = MutableStateFlow(false)
    val showDeleteConfirm: StateFlow<Boolean> = _showDeleteConfirm.asStateFlow()

    fun requestDelete(item: DepositTransactionItem) {
        pendingDelete = item
        _showDeleteConfirm.value = true
    }

    fun cancelDelete() {
        pendingDelete = null
        _showDeleteConfirm.value = false
    }

    fun confirmDelete() {
        val item = pendingDelete ?: return
        pendingDelete = null
        _showDeleteConfirm.value = false
        if (item.isLinkedToSimpleDebt && !item.isTransfer) {
            debtActions.guardDelete(item.transaction.id) { deleteNow(item) }
        } else {
            deleteNow(item)
        }
    }

    private fun deleteNow(item: DepositTransactionItem) {
        viewModelScope.launch {
            runCatching {
                val groupId = item.transaction.transferGroupId
                if (item.isTransfer && groupId != null) {
                    transactionRepository.deleteTransfer(groupId)
                    investmentFluctuationRepository.deleteByWithdrawalGroupId(groupId)
                    assetOperationRepository.deleteByWithdrawalGroupId(groupId)
                    savingsMovementRepository.deleteByGroupId(groupId)
                } else {
                    deleteTransactionUseCase(item.transaction)
                }
            }.onFailure { _errorMessage.value = it.message ?: "No se pudo eliminar" }
        }
    }
}