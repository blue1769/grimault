package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.entity.AccountSubtype.*
import com.blustar.grimault.domain.account.entity.AccountType.*
import com.blustar.grimault.domain.account.repository.AccountRepository
import com.blustar.grimault.domain.category.entity.CategoryItem
import com.blustar.grimault.domain.category.entity.CategoryType.EXPENSE
import com.blustar.grimault.domain.category.entity.CategoryType.INCOME
import com.blustar.grimault.domain.category.repository.CategoryItemRepository
import com.blustar.grimault.domain.ledger.dto.*
import com.blustar.grimault.domain.ledger.entity.EntryPair
import com.blustar.grimault.domain.ledger.entity.EntrySubject
import com.blustar.grimault.domain.ledger.entity.Transaction
import com.blustar.grimault.domain.ledger.entity.TransactionType
import com.blustar.grimault.domain.ledger.entity.TransactionType.*
import com.blustar.grimault.domain.ledger.mapper.TransactionMapper
import com.blustar.grimault.domain.ledger.repository.TransactionRepository
import com.blustar.grimault.global.error.ErrorCode.*
import com.blustar.grimault.global.error.GrimaultException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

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

        if (!hasOnlyAllowedFields(type, body)) {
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
        val account = retrieveValidAccount(body.accountId)
            .also { validateOpeningDate(it, body.date) }

        val item = retrieveValidCategoryItem(body.categoryItemId)

        if (account.subtype !in setOf(BANK, CASH, PREPAID, CREDIT_CARD)) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Account subtype not allowed for spending: ${account.subtype}",
            )
        }

        if (item.category.type != EXPENSE) {
            throw GrimaultException(
                INVALID_TRANSACTION_CATEGORY,
                "Category type not allowed for spending: ${item.category.type}",
            )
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

        val isAccountChanged = body.accountId.isPresent &&
                body.accountId.get() != currentAccount.id

        val isCategoryChanged = body.categoryItemId.isPresent &&
                body.categoryItemId.get() != currentItem.id

        val isAmountChanged = currentAmount.compareTo(amount) != 0

        val requiresEntryRebuild = isAmountChanged || isAccountChanged || isCategoryChanged

        val account = if (isAccountChanged)
            retrieveValidAccount(body.accountId.get())
        else
            currentAccount

        val item = if (isCategoryChanged)
            retrieveValidCategoryItem(body.categoryItemId.get())
        else
            currentItem

        if (isAccountChanged || date != currentTransaction.transactionDate) {
            validateOpeningDate(account, date)
        }

        if (body.merchant.isNull) {
            throw GrimaultException(
                INVALID_TRANSACTION_UPDATE,
                "Merchant cannot be null for spending",
            )
        }

        if (account.subtype !in setOf(BANK, CASH, PREPAID, CREDIT_CARD)) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Account subtype not allowed for spending: ${account.subtype}",
            )
        }

        if (item.category.type != EXPENSE) {
            throw GrimaultException(
                INVALID_TRANSACTION_CATEGORY,
                "Category type not allowed for spending: ${item.category.type}",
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
        val account = retrieveValidAccount(body.accountId)
            .also { validateOpeningDate(it, body.date) }

        val item = retrieveValidCategoryItem(body.categoryItemId)

        if (account.subtype !in setOf(BANK, CASH, PREPAID)) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Account subtype not allowed for income-receipt: ${account.subtype}",
            )
        }

        if (item.category.type != INCOME) {
            throw GrimaultException(
                INVALID_TRANSACTION_CATEGORY,
                "Category type not allowed for income-receipt: ${item.category.type}",
            )
        }

        return TransactionMapper.toEntity(body, account, item)
    }

    private fun createTransfer(body: TransferRequest): Transaction {
        if (body.sourceAccountId == body.targetAccountId) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Source and target accounts must be different: ${body.sourceAccountId}",
            )
        }

        val source = retrieveValidAccount(body.sourceAccountId)
            .also { validateOpeningDate(it, body.date) }

        val target = retrieveValidAccount(body.targetAccountId)
            .also { validateOpeningDate(it, body.date) }

        val isValidCombination = when (source.type) {
            ASSET -> target.type in setOf(ASSET, LIABILITY)
            LIABILITY -> target.type == ASSET
            EQUITY -> false
        }

        if (!isValidCombination) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Invalid transfer account combination: ${source.type} -> ${target.type}",
            )
        }

        return TransactionMapper.toEntity(body, source, target)
    }

    private fun createRefund(body: RefundRequest): Transaction {
        val account = retrieveValidAccount(body.accountId)
            .also { validateOpeningDate(it, body.date) }

        val item = retrieveValidCategoryItem(body.categoryItemId)

        if (account.subtype !in setOf(BANK, CASH, PREPAID, CREDIT_CARD)) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Account subtype not allowed for refund: ${account.subtype}",
            )
        }

        if (item.category.type != EXPENSE) {
            throw GrimaultException(
                INVALID_TRANSACTION_CATEGORY,
                "Category type not allowed for refund: ${item.category.type}",
            )
        }

        return TransactionMapper.toEntity(body, account, item)
    }

    private fun hasOnlyAllowedFields(
        type: TransactionType,
        body: UpdateTransactionRequest,
    ): Boolean {
        when (type) {
            SPENDING -> {
                if (body.sourceAccountId.isPresent ||
                    body.targetAccountId.isPresent
                )
                    return false
            }

            INCOME_RECEIPT -> {
                if (body.sourceAccountId.isPresent ||
                    body.targetAccountId.isPresent ||
                    body.paymentMethod.isPresent ||
                    body.isWaste.isPresent
                )
                    return false
            }

            TRANSFER -> {
                if (body.accountId.isPresent ||
                    body.categoryItemId.isPresent ||
                    body.merchant.isPresent ||
                    body.paymentMethod.isPresent ||
                    body.isWaste.isPresent
                )
                    return false
            }

            REFUND -> {
                if (body.sourceAccountId.isPresent ||
                    body.targetAccountId.isPresent ||
                    body.paymentMethod.isPresent ||
                    body.isWaste.isPresent
                ) {
                    return false
                }
            }

            OPENING_BALANCE -> return false
        }

        return true
    }

    private fun retrieveValidAccount(accountId: Int): Account {
        val account = accountRepository.findByIdOrNull(accountId)
            ?: throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Invalid account referenced: $accountId",
            )

        if (!account.isActive) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Referenced account is inactive: $accountId",
            )
        }

        return account
    }

    private fun validateOpeningDate(account: Account, transactionDate: LocalDate) {
        if (account.openingDate > transactionDate) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Transaction date precedes account opening date: ${account.id}",
            )
        }
    }

    private fun retrieveValidCategoryItem(categoryItemId: Int): CategoryItem {
        val item = categoryItemRepository.findByIdOrNull(categoryItemId)
            ?: throw GrimaultException(
                INVALID_TRANSACTION_CATEGORY,
                "Invalid category referenced: $categoryItemId",
            )

        if (!item.category.isActive || !item.isActive) {
            throw GrimaultException(
                INVALID_TRANSACTION_CATEGORY,
                "Referenced category is inactive: $categoryItemId",
            )
        }

        return item
    }

}
