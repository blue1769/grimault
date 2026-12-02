package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.repository.AccountRepository
import com.blustar.grimault.domain.category.entity.CategoryItem
import com.blustar.grimault.domain.category.repository.CategoryItemRepository
import com.blustar.grimault.domain.ledger.dto.*
import com.blustar.grimault.domain.ledger.entity.EntryPair
import com.blustar.grimault.domain.ledger.entity.EntrySubject
import com.blustar.grimault.domain.ledger.entity.Transaction
import com.blustar.grimault.domain.ledger.entity.TransactionType.*
import com.blustar.grimault.domain.ledger.mapper.TransactionMapper
import com.blustar.grimault.domain.ledger.repository.TransactionRepository
import com.blustar.grimault.global.error.ErrorCode.*
import com.blustar.grimault.global.error.GrimaultException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class TransactionService(
    private val accountRepository: AccountRepository,
    private val categoryItemRepository: CategoryItemRepository,
    private val transactionRepository: TransactionRepository,
) {

    @Transactional
    fun create(body: CreateTransactionRequest): TransactionResponse {
        val transaction = when (body) {
            is SpendingRequest -> createSpending(body)
            is IncomeReceiptRequest -> createIncomeReceipt(body)
            is TransferRequest -> createTransfer(body)
            is RefundRequest -> createRefund(body)
        }

        return TransactionMapper.toResponse(
            transactionRepository.save(transaction)
        )
    }

    @Transactional
    fun update(id: Long, body: UpdateTransactionRequest): TransactionResponse {
        val current = transactionRepository.findByIdForUpdate(id)
            ?: throw GrimaultException(
                TRANSACTION_NOT_FOUND,
                "Transaction not found: $id",
            )

        val type = current.type

        if (type == OPENING_BALANCE) {
            throw GrimaultException(OPENING_BALANCE_MODIFICATION_NOT_ALLOWED)
        }

        if (!body.hasOnlyAllowedFields(type)) {
            throw GrimaultException(
                TRANSACTION_UPDATE_FIELD_NOT_ALLOWED,
                "Request contains fields not allowed for transaction type: $type",
            )
        }

        val updated = when (type) {
            SPENDING -> updateSpending(current, body)
            INCOME_RECEIPT -> TODO()
            TRANSFER -> TODO()
            REFUND -> TODO()
        }

        return TransactionMapper.toResponse(updated)
    }

    private fun createSpending(body: SpendingRequest): Transaction {
        val account = findAccountById(body.accountId).also {
            TransactionValidator.requireActiveAccount(it)
            TransactionValidator.requireValidOpeningDate(it, body.date)
            TransactionValidator.requireAllowedAccountSubtype(SPENDING, it)
        }

        val item = findCategoryItemById(body.categoryItemId).also {
            TransactionValidator.requireSelectableCategoryItem(it)
            TransactionValidator.requireMatchingCategoryType(SPENDING, it)
        }

        return TransactionMapper.toEntity(body, account, item)
    }

    private fun updateSpending(
        currentTransaction: Transaction,
        body: UpdateTransactionRequest,
    ): Transaction {
        val debit = currentTransaction.debit
        val credit = currentTransaction.credit

        val currentAmount = debit.amount
        val currentAccount = requireNotNull(credit.account)
        val currentItem = requireNotNull(debit.categoryItem)

        val date = body.date.orElse(currentTransaction.transactionDate)
        val amount = body.amount.orElse(currentAmount)

        val isAccountChanged = body.accountId.isPresent && body.accountId.get() != currentAccount.id
        val isCategoryChanged = body.categoryItemId.isPresent && body.categoryItemId.get() != currentItem.id
        val isAmountChanged = currentAmount.compareTo(amount) != 0

        val requiresEntryRebuild = isAmountChanged || isAccountChanged || isCategoryChanged

        val account = if (isAccountChanged) {
            findAccountById(body.accountId.get()).also {
                TransactionValidator.requireActiveAccount(it)
                TransactionValidator.requireAllowedAccountSubtype(SPENDING, it)
            }
        } else {
            currentAccount
        }

        val item = if (isCategoryChanged) {
            findCategoryItemById(body.categoryItemId.get()).also {
                TransactionValidator.requireSelectableCategoryItem(it)
                TransactionValidator.requireMatchingCategoryType(SPENDING, it)
            }
        } else {
            currentItem
        }

        if (isAccountChanged || date != currentTransaction.transactionDate) {
            TransactionValidator.requireValidOpeningDate(account, date)
        }

        if (body.merchant.isNull) {
            throw GrimaultException(
                INVALID_TRANSACTION_UPDATE,
                "Merchant cannot be null for spending",
            )
        }

        val pair = if (requiresEntryRebuild) {
            EntryPair(
                debit = EntrySubject.Categorical(item),
                credit = EntrySubject.Financial(account),
            )
        } else {
            null
        }

        return TransactionMapper.toUpdateEntity(
            transaction = currentTransaction,
            date = date,
            merchant = body.merchant.orElse(currentTransaction.merchant),
            description = body.description.orElse(currentTransaction.description),
            paymentMethod = body.paymentMethod.orElse(currentTransaction.paymentMethod),
            tags = body.tags.orElse(currentTransaction.tags),
            isWaste = body.isWaste.orElse(currentTransaction.isWaste),
            amount = amount,
            pair = pair,
        )
    }

    private fun createIncomeReceipt(body: IncomeReceiptRequest): Transaction {
        val account = findAccountById(body.accountId).also {
            TransactionValidator.requireActiveAccount(it)
            TransactionValidator.requireValidOpeningDate(it, body.date)
            TransactionValidator.requireAllowedAccountSubtype(INCOME_RECEIPT, it)
        }

        val item = findCategoryItemById(body.categoryItemId).also {
            TransactionValidator.requireSelectableCategoryItem(it)
            TransactionValidator.requireMatchingCategoryType(INCOME_RECEIPT, it)
        }

        return TransactionMapper.toEntity(body, account, item)
    }

    private fun createTransfer(body: TransferRequest): Transaction {
        TransactionValidator.requireDistinctAccounts(body.sourceAccountId, body.targetAccountId)

        val source = findAccountById(body.sourceAccountId).also {
            TransactionValidator.requireActiveAccount(it)
            TransactionValidator.requireValidOpeningDate(it, body.date)
        }

        val target = findAccountById(body.targetAccountId).also {
            TransactionValidator.requireActiveAccount(it)
            TransactionValidator.requireValidOpeningDate(it, body.date)
        }

        TransactionValidator.requireValidTransferCombination(source, target)

        return TransactionMapper.toEntity(body, source, target)
    }

    private fun createRefund(body: RefundRequest): Transaction {
        val account = findAccountById(body.accountId).also {
            TransactionValidator.requireActiveAccount(it)
            TransactionValidator.requireValidOpeningDate(it, body.date)
            TransactionValidator.requireAllowedAccountSubtype(REFUND, it)
        }

        val item = findCategoryItemById(body.categoryItemId).also {
            TransactionValidator.requireSelectableCategoryItem(it)
            TransactionValidator.requireMatchingCategoryType(REFUND, it)
        }

        return TransactionMapper.toEntity(body, account, item)
    }

    private fun findAccountById(accountId: Int): Account =
        accountRepository.findByIdOrNull(accountId)
            ?: throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Invalid account referenced: $accountId",
            )

    private fun findCategoryItemById(itemId: Int): CategoryItem =
        categoryItemRepository.findByIdOrNull(itemId)
            ?: throw GrimaultException(
                INVALID_TRANSACTION_CATEGORY,
                "Invalid category referenced: $itemId",
            )

}
