package com.example.cuentaconmigo.features.reports

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cuentaconmigo.core.util.matchesSearchQuery
import com.example.cuentaconmigo.domain.model.AccountType
import com.example.cuentaconmigo.domain.model.CreditCardTransaction
import com.example.cuentaconmigo.domain.model.DepositAccount
import com.example.cuentaconmigo.domain.model.DestinationAccount
import com.example.cuentaconmigo.domain.model.SimpleDebtKind
import com.example.cuentaconmigo.domain.model.Transaction
import com.example.cuentaconmigo.domain.repository.CreditCardRepository
import com.example.cuentaconmigo.domain.repository.DepositAccountRepository
import com.example.cuentaconmigo.domain.repository.DestinationAccountRepository
import com.example.cuentaconmigo.domain.repository.SimpleDebtRepository
import com.example.cuentaconmigo.domain.repository.TransactionRepository
import com.example.cuentaconmigo.domain.usecase.DeleteTransactionUseCase
import com.example.cuentaconmigo.domain.usecase.credit_card.UpdateCreditCardTransactionUseCase
import com.example.cuentaconmigo.domain.usecase.credit_card.monthlyEffectiveRate
import com.example.cuentaconmigo.domain.usecase.simple_debt.GetDebtEditContextUseCase
import com.example.cuentaconmigo.domain.usecase.simple_debt.UpdateSimpleDebtTransactionUseCase
import com.example.cuentaconmigo.features.debts.LinkedDebtActions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountTransactionsViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val destinationAccountRepository: DestinationAccountRepository,
    private val creditCardRepository: CreditCardRepository,
    private val simpleDebtRepository: SimpleDebtRepository,
    private val deleteTransactionUseCase: DeleteTransactionUseCase,
    private val updateCreditCardTransactionUseCase: UpdateCreditCardTransactionUseCase,
    private val depositAccountRepository: DepositAccountRepository,
    getDebtEditContextUseCase: GetDebtEditContextUseCase,
    updateSimpleDebtTransactionUseCase: UpdateSimpleDebtTransactionUseCase,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val userId: Long = checkNotNull(savedStateHandle["userId"])
    private val destinationAccountId: Long = checkNotNull(savedStateHandle["destinationAccountId"])
    private val startDay: Long = checkNotNull(savedStateHandle["startDay"])
    private val endDay: Long = checkNotNull(savedStateHandle["endDay"])

    private val allTransactions: StateFlow<List<Transaction>> = flow {
        val account = destinationAccountRepository.getById(destinationAccountId)
        val isParentAccount = account?.parentAccountId == null &&
            (account?.type == AccountType.INVESTMENT || account?.type == AccountType.SAVINGS)
        val txFlow = if (isParentAccount) {
            transactionRepository.getByParentInvestmentAccount(destinationAccountId, startDay, endDay)
        } else {
            transactionRepository.getByDestinationAccount(destinationAccountId, startDay, endDay)
        }
        emitAll(txFlow)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val extractProtectedIds: StateFlow<Set<Long>> = flow {
        emit(creditCardRepository.getExtractLinkedTransactionIds())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val tcPurchaseLinkedIds: StateFlow<Set<Long>> = flow {
        emit(creditCardRepository.getTcPurchaseLinkedTransactionIds())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val simpleDebtLinkedIds: StateFlow<Set<Long>> = simpleDebtRepository.getAllLinkedTransactionIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val loanGivenLinkedIds: StateFlow<Set<Long>> =
        simpleDebtRepository.getLinkedTransactionIdsByKind(SimpleDebtKind.GIVEN)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    fun onSearchQueryChange(query: String) { _searchQuery.value = query }

    /** Whether the period has any movement at all, regardless of the active search. */
    val hasAnyTransactions: StateFlow<Boolean> = allTransactions.map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private data class SourceIds(
        val extract: Set<Long>, val tcPurchase: Set<Long>, val simpleDebt: Set<Long>, val loanGiven: Set<Long>
    )

    private val sourceIds = combine(
        extractProtectedIds, tcPurchaseLinkedIds, simpleDebtLinkedIds, loanGivenLinkedIds, ::SourceIds
    )

    val transactions: StateFlow<List<Transaction>> =
        combine(allTransactions, _searchQuery, sourceIds) { list, query, ids ->
            list.filter { tx ->
                matchesSearchQuery(
                    query, tx.amount, tx.description ?: "Sin descripción",
                    transactionSourceTag(
                        tx.id in ids.extract, tx.id in ids.tcPurchase,
                        tx.id in ids.simpleDebt, tx.id in ids.loanGiven
                    )
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var pendingDelete: Transaction? = null

    private val _showDeleteConfirm = MutableStateFlow(false)
    val showDeleteConfirm: StateFlow<Boolean> = _showDeleteConfirm.asStateFlow()

    fun requestDelete(tx: Transaction) {
        pendingDelete = tx
        _showDeleteConfirm.value = true
    }

    fun cancelDelete() {
        pendingDelete = null
        _showDeleteConfirm.value = false
    }

    fun confirmDelete() {
        val tx = pendingDelete ?: return
        pendingDelete = null
        _showDeleteConfirm.value = false
        if (tx.id in simpleDebtLinkedIds.value) {
            debtActions.guardDelete(tx.id) { deleteNow(tx) }
        } else {
            deleteNow(tx)
        }
    }

    private fun deleteNow(tx: Transaction) {
        viewModelScope.launch {
            runCatching { deleteTransactionUseCase(tx) }
                .onFailure { _errorMessage.value = it.message ?: "No se pudo eliminar" }
        }
    }

    // --- Edit of a credit card expense (same dialog as inside the card's movements) ---

    /** Card transaction being edited, loaded from the linked expense; null when no dialog is open. */
    data class CardTxEdit(val tx: CreditCardTransaction, val tem: Double)

    private val _cardTxEdit = MutableStateFlow<CardTxEdit?>(null)
    val cardTxEdit: StateFlow<CardTxEdit?> = _cardTxEdit.asStateFlow()

    val destinationAccounts: StateFlow<List<DestinationAccount>> =
        destinationAccountRepository.getByUser(userId)
            .map { list -> list.filter { it.type != AccountType.SAVINGS } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun clearError() { _errorMessage.value = null }

    // --- Edit / delete of loan and debt movements (same dialog as inside the debt) ---

    val debtActions = LinkedDebtActions(
        scope = viewModelScope,
        getContext = { getDebtEditContextUseCase(it) },
        updateDebtTx = { updateSimpleDebtTransactionUseCase(it) },
        onError = { _errorMessage.value = it }
    )

    val depositAccounts: StateFlow<List<DepositAccount>> =
        depositAccountRepository.getByUser(userId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun requestCardTxEdit(tx: Transaction) {
        viewModelScope.launch {
            runCatching {
                val cardTx = creditCardRepository.getTransactionByLinkedId(tx.id)
                if (cardTx == null || cardTx.extractId != null) {
                    _errorMessage.value = "Este movimiento no se puede editar desde aquí"
                    return@runCatching
                }
                val card = creditCardRepository.getById(cardTx.creditCardId).first()
                _cardTxEdit.value = CardTxEdit(
                    tx = cardTx,
                    tem = card?.let { monthlyEffectiveRate(it.interestRateAnnual) } ?: 0.0
                )
            }.onFailure { _errorMessage.value = it.message ?: "No se pudo abrir el movimiento" }
        }
    }

    fun cancelCardTxEdit() { _cardTxEdit.value = null }

    fun updateCardTransaction(tx: CreditCardTransaction) {
        _cardTxEdit.value = null
        viewModelScope.launch {
            runCatching { updateCreditCardTransactionUseCase(tx) }
                .onFailure { _errorMessage.value = it.message ?: "No se pudo guardar el cambio" }
        }
    }
}
