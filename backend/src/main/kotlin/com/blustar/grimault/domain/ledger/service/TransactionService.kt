package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.repository.AccountRepository
import com.blustar.grimault.domain.category.entity.CategoryItem
import com.blustar.grimault.domain.category.repository.CategoryItemRepository
import com.blustar.grimault.domain.ledger.dto.*
import com.blustar.grimault.domain.ledger.entity.*
import com.blustar.grimault.domain.ledger.entity.TransactionType.*
import com.blustar.grimault.domain.ledger.repository.TransactionQueryRepository
import com.blustar.grimault.domain.ledger.repository.TransactionRepository
import com.blustar.grimault.global.error.ErrorCode.*
import com.blustar.grimault.global.error.GrimaultException
import com.blustar.grimault.global.pagination.CursorSlice
import com.blustar.grimault.global.pagination.CursorSliceFactory
import org.openapitools.jackson.nullable.JsonNullable
import org.springframework.data.domain.Sort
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
    private val transactionQueryRepository: TransactionQueryRepository,
) {

    fun findAll(
        startDate: LocalDate,
        endDate: LocalDate,
        direction: Sort.Direction,
        size: Int,
        types: List<String>?,
        keyword: String?,
        accountId: Int?,
        categoryItemId: Int?,
        cursor: TransactionCursor?,
    ): CursorSlice<TransactionResponse> {
        if (startDate.isAfter(endDate)) {
            throw GrimaultException(INVALID_TRANSACTION_DATE_RANGE, "Start date must not be after end date")
        }

        if (cursor != null && (cursor.id <= 0 || cursor.date !in startDate..endDate)) {
            throw GrimaultException(INVALID_TRANSACTION_CURSOR, "Invalid transaction cursor")
        }

        val transactions = transactionQueryRepository.findAll(
            startDate = startDate,
            endDate = endDate,
            direction = direction,
            size = size,
            types = parseTypes(types),
            keyword = keyword,
            accountId = accountId,
            categoryItemId = categoryItemId,
            cursor = cursor,
        )

        return CursorSliceFactory
            .create(transactions, size) { TransactionCursor(it.transactionDate, requireNotNull(it.id)) }
            .map(TransactionMapper::toResponse)
    }

    fun findById(id: Long): TransactionResponse {
        val transaction = transactionRepository.findByIdOrNull(id)
            ?: throw GrimaultException(TRANSACTION_NOT_FOUND, "Transaction not found: $id")

        return TransactionMapper.toResponse(transaction)
    }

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
            ?: throw GrimaultException(TRANSACTION_NOT_FOUND, "Transaction not found: $id")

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

        if (type == SPENDING && body.merchant.isNull) {
            throw GrimaultException(INVALID_TRANSACTION_UPDATE, "Merchant cannot be null for spending")
        }

        val date = body.date.orElse(current.transactionDate)

        val currentAmount = current.debit.amount
        val amount = body.amount.orElse(currentAmount)

        val pair = when (type) {
            SPENDING, INCOME_RECEIPT, REFUND -> resolveCategorizedPair(current, body, date)
            TRANSFER -> resolveTransferPair(current, body, date)
        }

        val requiresEntryRebuild = currentAmount.compareTo(amount) != 0 ||
                !pair.debit.references(current.debit) ||
                !pair.credit.references(current.credit)

        val updated = TransactionMapper.toUpdateEntity(
            transaction = current,
            date = date,
            merchant = body.merchant.orElse(current.merchant),
            description = body.description.orElse(current.description),
            paymentMethod = body.paymentMethod.orElse(current.paymentMethod),
            tags = body.tags.orElse(current.tags),
            isWaste = body.isWaste.orElse(current.isWaste),
            amount = amount,
            pair = pair.takeIf { requiresEntryRebuild },
        )

        return TransactionMapper.toResponse(updated)
    }

    @Transactional
    fun delete(id: Long) {
        val transaction = transactionRepository.findByIdForUpdate(id)
            ?: throw GrimaultException(TRANSACTION_NOT_FOUND, "Transaction not found: $id")

        if (transaction.type == OPENING_BALANCE) {
            throw GrimaultException(OPENING_BALANCE_DELETION_NOT_ALLOWED)
        }

        transactionRepository.delete(transaction)
    }

    private fun parseTypes(strTypes: List<String>?): List<TransactionType> {
        if (strTypes == null) return emptyList()

        if (strTypes.isEmpty()) {
            throw GrimaultException(INVALID_TRANSACTION_TYPE, "Transaction types must not be empty")
        }

        return strTypes.map {
            TransactionType.fromNameOrNull(it.trim())
                ?: throw GrimaultException(INVALID_TRANSACTION_TYPE, "Invalid transaction type: $it")
        }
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
            ?: throw GrimaultException(INVALID_TRANSACTION_ACCOUNT, "Invalid account referenced: $accountId")

    private fun findCategoryItemById(itemId: Int): CategoryItem =
        categoryItemRepository.findByIdOrNull(itemId)
            ?: throw GrimaultException(INVALID_TRANSACTION_CATEGORY, "Invalid category referenced: $itemId")

    private fun resolveAccount(
        type: TransactionType,
        current: Account,
        requestedId: JsonNullable<Int>,
        date: LocalDate,
        dateChanged: Boolean,
    ): Account {
        val accountId = requestedId.orElse(requireNotNull(current.id))
        val isChanged = accountId != current.id

        val account = if (isChanged) {
            findAccountById(accountId).also {
                TransactionValidator.requireActiveAccount(it)
                TransactionValidator.requireAllowedAccountSubtype(type, it)
            }
        } else {
            current
        }

        if (isChanged || dateChanged) {
            TransactionValidator.requireValidOpeningDate(account, date)
        }

        return account
    }

    private fun resolveCategoryItem(
        type: TransactionType,
        current: CategoryItem,
        requestedId: JsonNullable<Int>,
    ): CategoryItem {
        val itemId = requestedId.orElse(requireNotNull(current.id))

        if (itemId == current.id) {
            return current
        }

        return findCategoryItemById(itemId).also {
            TransactionValidator.requireSelectableCategoryItem(it)
            TransactionValidator.requireMatchingCategoryType(type, it)
        }
    }

    private fun resolveCategorizedPair(
        current: Transaction,
        body: UpdateTransactionRequest,
        date: LocalDate,
    ): EntryPair {
        val type = current.type
        val isSpending = type == SPENDING
        val dateChanged = date != current.transactionDate

        val currentAccount = requireNotNull(
            if (isSpending) current.credit.account
            else current.debit.account
        )

        val currentItem = requireNotNull(
            if (isSpending) current.debit.categoryItem
            else current.credit.categoryItem
        )

        val account = resolveAccount(type, currentAccount, body.accountId, date, dateChanged)
        val item = resolveCategoryItem(type, currentItem, body.categoryItemId)

        val financial = EntrySubject.Financial(account)
        val categorical = EntrySubject.Categorical(item)

        return if (isSpending) {
            EntryPair(debit = categorical, credit = financial)
        } else {
            EntryPair(debit = financial, credit = categorical)
        }
    }

    private fun resolveTransferPair(
        current: Transaction,
        body: UpdateTransactionRequest,
        date: LocalDate,
    ): EntryPair {
        val dateChanged = date != current.transactionDate

        val source = resolveAccount(
            TRANSFER,
            requireNotNull(current.credit.account),
            body.sourceAccountId,
            date,
            dateChanged,
        )

        val target = resolveAccount(
            TRANSFER,
            requireNotNull(current.debit.account),
            body.targetAccountId,
            date,
            dateChanged,
        )

        val accountPairChanged = source.id != current.credit.account?.id || target.id != current.debit.account?.id

        if (accountPairChanged) {
            TransactionValidator.requireDistinctAccounts(
                requireNotNull(source.id),
                requireNotNull(target.id),
            )

            TransactionValidator.requireValidTransferCombination(source, target)
        }

        return EntryPair(
            debit = EntrySubject.Financial(target),
            credit = EntrySubject.Financial(source),
        )
    }

    private fun EntrySubject.references(entry: LedgerEntry): Boolean = when (this) {
        is EntrySubject.Financial -> account.id == entry.account?.id
        is EntrySubject.Categorical -> item.id == entry.categoryItem?.id
    }

}
