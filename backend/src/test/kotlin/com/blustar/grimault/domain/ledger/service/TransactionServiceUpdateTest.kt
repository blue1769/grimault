package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.entity.AccountSubtype
import com.blustar.grimault.domain.account.entity.AccountSubtype.*
import com.blustar.grimault.domain.account.entity.AccountType
import com.blustar.grimault.domain.account.repository.AccountRepository
import com.blustar.grimault.domain.category.entity.Category
import com.blustar.grimault.domain.category.entity.CategoryItem
import com.blustar.grimault.domain.category.entity.CategoryType
import com.blustar.grimault.domain.category.repository.CategoryItemRepository
import com.blustar.grimault.domain.ledger.dto.TransactionResponse
import com.blustar.grimault.domain.ledger.dto.TransferMetadata
import com.blustar.grimault.domain.ledger.dto.UpdateTransactionRequest
import com.blustar.grimault.domain.ledger.entity.LedgerEntry
import com.blustar.grimault.domain.ledger.entity.LedgerEntryType
import com.blustar.grimault.domain.ledger.entity.LedgerEntryType.*
import com.blustar.grimault.domain.ledger.entity.Transaction
import com.blustar.grimault.domain.ledger.entity.TransactionType
import com.blustar.grimault.domain.ledger.entity.TransactionType.*
import com.blustar.grimault.domain.ledger.repository.TransactionQueryRepository
import com.blustar.grimault.domain.ledger.repository.TransactionRepository
import com.blustar.grimault.global.error.ErrorCode
import com.blustar.grimault.global.error.ErrorCode.*
import com.blustar.grimault.global.error.GrimaultException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import org.openapitools.jackson.nullable.JsonNullable
import org.openapitools.jackson.nullable.JsonNullable.of
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.Optional
import java.util.stream.Stream

class TransactionServiceUpdateTest {
    private val accountRepository = mockk<AccountRepository>()
    private val categoryItemRepository = mockk<CategoryItemRepository>()
    private val transactionRepository = mockk<TransactionRepository>()
    private val transactionQueryRepository = mockk<TransactionQueryRepository>()
    private val service = TransactionService(accountRepository, categoryItemRepository, transactionRepository, transactionQueryRepository)
    private val originalAmount = BigDecimal("48000.00")
    private val changedAmount = BigDecimal("47500.25")
    private val originalDate = LocalDate.parse("2026-01-07")

    // update-transaction.md
    @ParameterizedTest(name = "{0} {1} {2} → {3} / {4}, {5}")
    @CsvSource(
        "01, SPENDING, BANK, CREDIT_CARD, EXPENSE, LIABILITY",
        "01, SPENDING, CREDIT_CARD, BANK, EXPENSE, ASSET",
        "02, INCOME_RECEIPT, BANK, BANK, ASSET, REVENUE",
        "03, REFUND, CREDIT_CARD, BANK, ASSET, EXPENSE",
        "03, REFUND, BANK, CREDIT_CARD, LIABILITY, EXPENSE",
        "04, TRANSFER, BANK, BANK, ASSET, ASSET",
        "05, TRANSFER, BANK, LOAN, ASSET, LIABILITY",
    )
    fun `거래 유형과 변경된 참조에 맞춰 분개를 재구성하고 응답을 반환한다`(
        candidate: String,
        type: TransactionType,
        oldSubtype: AccountSubtype,
        newSubtype: AccountSubtype,
        debitType: LedgerEntryType,
        creditType: LedgerEntryType,
    ) {
        val currentAccount = account(1, oldSubtype)
        val currentTarget = if (candidate == "04") account(2, CREDIT_CARD) else account(2)
        val replacement = account(3, newSubtype)
        val current = transaction(type, currentAccount, target = currentTarget, merchant = "기존 거래처")
        val before = header(current)
        val oldEntries = current.entries.toList()
        val description = "변경 상세"
        val expectedAmount = if (type in setOf(INCOME_RECEIPT, REFUND)) changedAmount else originalAmount
        val newItem = if (type == TRANSFER) null else categoryItem(4, categoryType(type))
        every { accountRepository.findById(3) } returns Optional.of(replacement)
        newItem?.let { every { categoryItemRepository.findById(4) } returns Optional.of(it) }
        val request = when (candidate) {
            "04" -> UpdateTransactionRequest(targetAccountId = of(3), description = of(description))
            "05" -> UpdateTransactionRequest(sourceAccountId = of(3), description = of(description))
            else -> UpdateTransactionRequest(
                accountId = of(3),
                categoryItemId = of(4),
                amount = if (type == SPENDING) JsonNullable.undefined() else of(expectedAmount),
                description = of(description),
            )
        }

        val response = service.update(100L, request)

        assertEquals(before.copy(description = description), header(current))
        assertRebuilt(current, oldEntries)
        when (candidate) {
            "04" -> assertPair(current, expectedAmount, debitType, creditType, replacement, currentAccount)
            "05" -> assertPair(current, expectedAmount, debitType, creditType, currentTarget, replacement)
            else -> assertCategorizedPair(current, expectedAmount, replacement, requireNotNull(newItem), debitType, creditType)
        }
        assertResponse(current, response, expectedAmount)
    }

    // update-transaction-entry-rebuild.md
    @ParameterizedTest(name = "{0} {1}")
    @CsvSource("06, 생략", "07, 헤더", "08, 날짜", "09, 동일 값")
    fun `분개에 영향을 주지 않는 수정에서는 기존 분개를 유지한다`(candidate: String, scenario: String) {
        val current = transaction(SPENDING)
        val before = header(current)
        val originalEntries = current.entries.map(::entryState)
        val date = originalDate.plusDays(1)
        val request = when (candidate) {
            "06" -> UpdateTransactionRequest()
            "07" -> UpdateTransactionRequest(description = of("새 상세"), isWaste = of(false))
            "08" -> UpdateTransactionRequest(date = of(date))
            "09" -> UpdateTransactionRequest(amount = of(BigDecimal("48000")), accountId = of(1), categoryItemId = of(2))
            else -> error(scenario)
        }
        val expectedHeader = when (candidate) {
            "07" -> before.copy(description = "새 상세", isWaste = false)
            "08" -> before.copy(date = date)
            else -> before
        }

        val response = service.update(100L, request)

        assertEquals(expectedHeader, header(current))
        assertEntriesUnchanged(originalEntries, current)
        assertBalanced(current)
        assertResponse(current, response, originalAmount)
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource("10, 금액", "11, 금융 계정", "12, 손익 분류")
    fun `금액 또는 참조 중 하나만 변경해도 전체 분개를 재구성한다`(candidate: String, scenario: String) {
        val oldAccount = account(1)
        val oldItem = categoryItem(2)
        val current = transaction(SPENDING, oldAccount, oldItem)
        val before = header(current)
        val oldEntries = current.entries.toList()
        val expectedAccount = if (candidate == "11") account(3) else oldAccount
        val expectedItem = if (candidate == "12") categoryItem(4) else oldItem
        val expectedAmount = if (candidate == "10") changedAmount else originalAmount
        val request = when (candidate) {
            "10" -> UpdateTransactionRequest(amount = of(changedAmount))
            "11" -> {
                every { accountRepository.findById(3) } returns Optional.of(expectedAccount)
                UpdateTransactionRequest(accountId = of(3))
            }
            "12" -> {
                every { categoryItemRepository.findById(4) } returns Optional.of(expectedItem)
                UpdateTransactionRequest(categoryItemId = of(4))
            }
            else -> error(scenario)
        }

        val response = service.update(100L, request)

        assertEquals(before, header(current))
        assertRebuilt(current, oldEntries)
        assertCategorizedPair(current, expectedAmount, expectedAccount, expectedItem, EXPENSE, ASSET)
        assertResponse(current, response, expectedAmount)
    }

    // update-transaction-invalid-account.md
    @ParameterizedTest(name = "{0} {1} / ID 명시 {2}")
    @CsvSource("13, SPENDING, false", "14, SPENDING, true", "13, TRANSFER, false", "14, TRANSFER, true")
    fun `기존 비활성 금융 계정의 참조를 유지할 수 있다`(candidate: String, type: TransactionType, explicit: Boolean) {
        val inactive = account(1, if (type == SPENDING) CREDIT_CARD else BANK, active = false)
        val target = account(2)
        val item = categoryItem(2)
        val current = transaction(type, inactive, item, target)
        val oldEntries = current.entries.toList()
        val requestedId = if (explicit) of(1) else JsonNullable.undefined()
        val request = if (type == SPENDING) {
            UpdateTransactionRequest(amount = of(changedAmount), accountId = requestedId)
        } else {
            UpdateTransactionRequest(amount = of(changedAmount), sourceAccountId = requestedId)
        }

        val response = service.update(100L, request)

        assertRebuilt(current, oldEntries)
        if (type == SPENDING) {
            assertCategorizedPair(current, changedAmount, inactive, item, EXPENSE, LIABILITY)
        } else {
            assertPair(current, changedAmount, ASSET, ASSET, target, inactive)
        }
        assertResponse(current, response, changedAmount)
        verify(exactly = 0) { accountRepository.findById(any()) }
    }

    @ParameterizedTest(name = "{0} 변경 계정 존재 {1}")
    @CsvSource("15, false", "16, true")
    fun `존재하지 않거나 비활성 상태인 금융 계정으로 변경할 수 없다`(candidate: String, exists: Boolean) {
        val current = transaction(SPENDING)
        val replacement = if (exists) account(3, active = false) else null
        every { accountRepository.findById(3) } returns Optional.ofNullable(replacement)

        assertRejected(current, UpdateTransactionRequest(accountId = of(3)), INVALID_TRANSACTION_ACCOUNT)
    }

    @ParameterizedTest(name = "17 {0} / {1}")
    @CsvSource("SPENDING, LOAN", "INCOME_RECEIPT, CREDIT_CARD", "REFUND, LOAN")
    fun `거래 유형에서 허용하지 않는 금융 계정 subtype으로 변경할 수 없다`(
        type: TransactionType,
        subtype: AccountSubtype,
    ) {
        val current = transaction(type)
        every { accountRepository.findById(3) } returns Optional.of(account(3, subtype))

        assertRejected(current, UpdateTransactionRequest(accountId = of(3)), INVALID_TRANSACTION_ACCOUNT)
    }

    @ParameterizedTest(name = "18 {0}")
    @CsvSource("목적계정을 원계정으로 변경", "원계정을 목적계정으로 변경", "부채 계정 간 이체로 변경")
    fun `이체 계정 변경 후 동일 계정 또는 허용되지 않는 조합이면 수정에 실패한다`(scenario: String) {
        val source = account(1)
        val target = account(2, if (scenario == "부채 계정 간 이체로 변경") CREDIT_CARD else BANK)
        val current = transaction(TRANSFER, source, target = target)
        val request = when (scenario) {
            "목적계정을 원계정으로 변경" -> {
                every { accountRepository.findById(1) } returns Optional.of(source)
                UpdateTransactionRequest(targetAccountId = of(1))
            }
            "원계정을 목적계정으로 변경" -> {
                every { accountRepository.findById(2) } returns Optional.of(target)
                UpdateTransactionRequest(sourceAccountId = of(2))
            }
            "부채 계정 간 이체로 변경" -> {
                every { accountRepository.findById(3) } returns Optional.of(account(3, LOAN))
                UpdateTransactionRequest(sourceAccountId = of(3))
            }
            else -> error(scenario)
        }

        assertRejected(current, request, INVALID_TRANSACTION_ACCOUNT)
    }

    // update-transaction-invalid-category.md
    @ParameterizedTest(name = "{0} 대분류 활성 {1} / 소분류 활성 {2} / ID 명시 {3}")
    @CsvSource("19, true, false, false", "19, true, false, true", "20, false, true, false", "20, false, true, true")
    fun `기존 선택 불가능한 소분류의 참조를 유지할 수 있다`(
        candidate: String,
        groupActive: Boolean,
        itemActive: Boolean,
        explicit: Boolean,
    ) {
        val account = account(1)
        val item = categoryItem(2, groupActive = groupActive, itemActive = itemActive)
        val current = transaction(SPENDING, account, item)
        val oldEntries = current.entries.toList()
        val request = UpdateTransactionRequest(
            amount = of(changedAmount),
            categoryItemId = if (explicit) of(2) else JsonNullable.undefined(),
        )

        val response = service.update(100L, request)

        assertRebuilt(current, oldEntries)
        assertCategorizedPair(current, changedAmount, account, item, EXPENSE, ASSET)
        assertResponse(current, response, changedAmount)
        verify(exactly = 0) { categoryItemRepository.findById(any()) }
    }

    @ParameterizedTest(name = "{0} 소분류 존재 {1} / 대분류 활성 {2} / 소분류 활성 {3}")
    @CsvSource("21, false, , ", "22, true, true, false", "22, true, false, true")
    fun `존재하지 않거나 선택 불가능한 소분류로 변경할 수 없다`(
        candidate: String,
        exists: Boolean,
        groupActive: Boolean?,
        itemActive: Boolean?,
    ) {
        val current = transaction(SPENDING)
        val replacement = if (exists) {
            categoryItem(4, groupActive = requireNotNull(groupActive), itemActive = requireNotNull(itemActive))
        } else {
            null
        }
        every { categoryItemRepository.findById(4) } returns Optional.ofNullable(replacement)

        assertRejected(current, UpdateTransactionRequest(categoryItemId = of(4)), INVALID_TRANSACTION_CATEGORY)
    }

    @ParameterizedTest(name = "23 {0} / {1}")
    @CsvSource("SPENDING, INCOME", "INCOME_RECEIPT, EXPENSE", "REFUND, INCOME")
    fun `거래 유형과 일치하지 않는 손익 분류로 변경할 수 없다`(type: TransactionType, categoryType: CategoryType) {
        val current = transaction(type)
        every { categoryItemRepository.findById(4) } returns Optional.of(categoryItem(4, categoryType))

        assertRejected(current, UpdateTransactionRequest(categoryItemId = of(4)), INVALID_TRANSACTION_CATEGORY)
    }

    // update-transaction-date-validation.md
    @Test
    fun `변경 계정의 원장 시작일 당일 거래를 허용한다`() {
        val item = categoryItem(2)
        val current = transaction(SPENDING, item = item, date = originalDate.minusDays(1))
        val replacement = account(3, CREDIT_CARD, openingDate = originalDate)
        every { accountRepository.findById(3) } returns Optional.of(replacement)
        val request = UpdateTransactionRequest(accountId = of(3), date = of(originalDate))

        val response = service.update(100L, request)

        assertEquals(originalDate, current.transactionDate)
        assertCategorizedPair(current, originalAmount, replacement, item, EXPENSE, LIABILITY)
        assertResponse(current, response, originalAmount)
    }

    @ParameterizedTest(name = "{0} 계정 변경 {1}")
    @CsvSource("25, false", "26, true")
    fun `거래일 또는 계정 변경에 따른 원장 시작일 위반을 거부한다`(candidate: String, changeAccount: Boolean) {
        val current = transaction(SPENDING, account(1, openingDate = originalDate))
        val request = if (changeAccount) {
            every { accountRepository.findById(3) } returns Optional.of(account(3, openingDate = originalDate.plusDays(1)))
            UpdateTransactionRequest(accountId = of(3))
        } else {
            UpdateTransactionRequest(date = of(originalDate.minusDays(1)))
        }

        assertRejected(current, request, INVALID_TRANSACTION_ACCOUNT)
    }

    @ParameterizedTest(name = "27 원계정 시작일 {0} / 목적계정 시작일 {1}")
    @CsvSource("2026-02-01, 2026-01-01", "2026-01-01, 2026-02-01")
    fun `이체 거래일 변경 시 모든 참여 계정의 원장 시작일을 검증한다`(sourceOpening: String, targetOpening: String) {
        val current = transaction(
            TRANSFER,
            account(1, openingDate = LocalDate.parse(sourceOpening)),
            target = account(2, openingDate = LocalDate.parse(targetOpening)),
            date = LocalDate.parse("2026-02-01"),
        )
        val request = UpdateTransactionRequest(date = of(LocalDate.parse("2026-01-31")))

        assertRejected(current, request, INVALID_TRANSACTION_ACCOUNT)
    }

    // update-transaction-policy.md
    @ParameterizedTest(name = "{0} {1} / {2}")
    @CsvSource(
        "28, SPENDING, 상세 변경",
        "29, SPENDING, 선택 속성 제거",
        "29, SPENDING, 선택 속성 설정",
        "29, INCOME_RECEIPT, 선택 속성 제거",
        "29, INCOME_RECEIPT, 선택 속성 설정",
        "29, REFUND, 선택 속성 제거",
        "29, REFUND, 선택 속성 설정",
        "29, TRANSFER, 선택 속성 제거",
        "29, TRANSFER, 선택 속성 설정",
    )
    fun `생략된 속성을 유지하고 전달된 선택 속성의 값을 변경한다`(
        candidate: String,
        type: TransactionType,
        scenario: String,
    ) {
        val setting = scenario == "선택 속성 설정"
        val current = transaction(
            type,
            merchant = if (type == TRANSFER || (setting && type != SPENDING)) null else "기존 거래처",
            paymentMethod = if (type == SPENDING && !setting) "기존 결제수단" else null,
            tags = if (type != INCOME_RECEIPT && !setting) "기존 태그" else null,
        )
        val before = header(current)
        val originalEntries = current.entries.map(::entryState)
        val merchant = if (setting) "새 거래처" else null
        val paymentMethod = if (setting) "새 결제수단" else null
        val tags = if (setting) "새 태그" else null
        val (request, expectedHeader) = when {
            candidate == "28" -> UpdateTransactionRequest(description = of("새 상세")) to
                before.copy(description = "새 상세")
            type == SPENDING -> UpdateTransactionRequest(
                paymentMethod = of(paymentMethod),
                tags = of(tags),
                isWaste = if (setting) JsonNullable.undefined() else of(false),
            ) to before.copy(paymentMethod = paymentMethod, tags = tags, isWaste = setting)
            type == INCOME_RECEIPT -> UpdateTransactionRequest(merchant = of(merchant)) to
                before.copy(merchant = merchant)
            type == REFUND -> UpdateTransactionRequest(merchant = of(merchant), tags = of(tags)) to
                before.copy(merchant = merchant, tags = tags)
            else -> UpdateTransactionRequest(tags = of(tags)) to before.copy(tags = tags)
        }

        val response = service.update(100L, request)

        assertEquals(expectedHeader, header(current))
        assertEntriesUnchanged(originalEntries, current)
        assertResponse(current, response, originalAmount)
    }

    @Test
    fun `소비 거래의 필수 거래처 제거를 거부한다`() {
        val current = transaction(SPENDING)

        assertRejected(current, UpdateTransactionRequest(merchant = of(null)), INVALID_TRANSACTION_UPDATE)
    }

    @ParameterizedTest(name = "31 {0} / {1} / 명시적 null {2}")
    @MethodSource("disallowedFields")
    fun `거래 유형에서 사용하지 않는 속성의 전달을 거부한다`(
        type: TransactionType,
        field: String,
        explicitNull: Boolean,
    ) {
        val current = transaction(type)
        val id = of<Int>(if (explicitNull) null else 3)
        val text = of<String>(if (explicitNull) null else "변경 값")
        val request = when (field) {
            "sourceAccountId" -> UpdateTransactionRequest(sourceAccountId = id)
            "targetAccountId" -> UpdateTransactionRequest(targetAccountId = id)
            "accountId" -> UpdateTransactionRequest(accountId = id)
            "categoryItemId" -> UpdateTransactionRequest(categoryItemId = id)
            "merchant" -> UpdateTransactionRequest(merchant = text)
            "paymentMethod" -> UpdateTransactionRequest(paymentMethod = text)
            "isWaste" -> UpdateTransactionRequest(isWaste = of(if (explicitNull) null else true))
            else -> error(field)
        }

        assertRejected(current, request, TRANSACTION_UPDATE_FIELD_NOT_ALLOWED)
    }

    @Test
    fun `기초 잔액 거래의 수정을 거부한다`() {
        val current = transaction(OPENING_BALANCE, target = account(2, CAPITAL))

        assertRejected(
            current,
            UpdateTransactionRequest(description = of("새 상세")),
            OPENING_BALANCE_MODIFICATION_NOT_ALLOWED,
        )
    }

    @Test
    fun `존재하지 않는 거래의 수정을 거부한다`() {
        every { transactionRepository.findByIdForUpdate(100L) } returns null
        val request = UpdateTransactionRequest(description = of("새 상세"))

        val exception = assertThrows(GrimaultException::class.java) { service.update(100L, request) }

        assertEquals(TRANSACTION_NOT_FOUND, exception.errorCode)
        verify(exactly = 0) { accountRepository.findById(any()) }
        verify(exactly = 0) { categoryItemRepository.findById(any()) }
        verify(exactly = 0) { transactionRepository.save(any()) }
    }

    private fun account(
        id: Int,
        subtype: AccountSubtype = BANK,
        openingDate: LocalDate = LocalDate.parse("2026-01-01"),
        active: Boolean = true,
    ): Account {
        val type = when (subtype) {
            CREDIT_CARD, LOAN -> AccountType.LIABILITY
            CAPITAL -> AccountType.EQUITY
            else -> AccountType.ASSET
        }
        return Account(id, "계정 $id", type, subtype, openingDate, isActive = active)
    }

    private fun categoryType(type: TransactionType): CategoryType =
        if (type == INCOME_RECEIPT) CategoryType.INCOME else CategoryType.EXPENSE

    private fun categoryItem(
        id: Int,
        type: CategoryType = CategoryType.EXPENSE,
        groupActive: Boolean = true,
        itemActive: Boolean = true,
    ): CategoryItem {
        val group = Category(id, type, "대분류 $id", isActive = groupActive, sortOrder = 1)
        return CategoryItem(id, group, "소분류 $id", isActive = itemActive, sortOrder = 1)
    }

    private fun transaction(
        type: TransactionType,
        account: Account = account(1),
        item: CategoryItem = categoryItem(2, categoryType(type)),
        target: Account = account(2),
        date: LocalDate = originalDate,
        merchant: String? = if (type == SPENDING) "기존 거래처" else null,
        paymentMethod: String? = if (type == SPENDING) "기존 결제수단" else null,
        tags: String? = if (type == SPENDING) "기존 태그" else null,
    ): Transaction {
        val current = Transaction(
            id = 100L,
            transactionDate = date,
            type = type,
            merchant = merchant,
            description = "기존 상세",
            paymentMethod = paymentMethod,
            tags = tags,
            isWaste = type == SPENDING,
            createdAt = OffsetDateTime.parse("2026-01-07T10:00:00+09:00"),
        )
        val financialType = if (account.type == AccountType.LIABILITY) LIABILITY else ASSET
        val targetType = if (target.type == AccountType.LIABILITY) LIABILITY else ASSET
        val positive = originalAmount
        val negative = originalAmount.negate()
        val entries = when (type) {
            SPENDING -> listOf(
                LedgerEntry(101L, current, null, item, positive, EXPENSE),
                LedgerEntry(102L, current, account, null, negative, financialType),
            )
            INCOME_RECEIPT, REFUND -> listOf(
                LedgerEntry(101L, current, account, null, positive, financialType),
                LedgerEntry(102L, current, null, item, negative, if (type == REFUND) EXPENSE else REVENUE),
            )
            TRANSFER -> listOf(
                LedgerEntry(101L, current, target, null, positive, targetType),
                LedgerEntry(102L, current, account, null, negative, financialType),
            )
            OPENING_BALANCE -> listOf(
                LedgerEntry(101L, current, account, null, positive, financialType),
                LedgerEntry(102L, current, target, null, negative, EQUITY),
            )
        }
        current.entries.addAll(entries)
        every { transactionRepository.findByIdForUpdate(100L) } returns current
        return current
    }

    private data class Header(
        val id: Long?,
        val type: TransactionType,
        val createdAt: OffsetDateTime,
        val date: LocalDate,
        val merchant: String?,
        val description: String,
        val paymentMethod: String?,
        val tags: String?,
        val isWaste: Boolean,
    )

    private fun header(transaction: Transaction) = Header(
        transaction.id, transaction.type, transaction.createdAt, transaction.transactionDate,
        transaction.merchant, transaction.description, transaction.paymentMethod, transaction.tags, transaction.isWaste,
    )

    private data class EntryState(
        val entry: LedgerEntry,
        val id: Long?,
        val transaction: Transaction,
        val account: Account?,
        val item: CategoryItem?,
        val amount: BigDecimal,
        val type: LedgerEntryType,
    )

    private fun entryState(entry: LedgerEntry) = EntryState(
        entry, entry.id, entry.transaction, entry.account, entry.categoryItem, entry.amount, entry.entryType,
    )

    private fun assertEntriesUnchanged(before: List<EntryState>, current: Transaction) {
        assertEquals(2, current.entries.size)
        for (entry in current.entries) {
            val original = before.singleOrNull { it.entry === entry }
            assertNotNull(original, "기존 분개 인스턴스가 유지되어야 한다")
            assertEquals(original, entryState(entry))
        }
        assertTrue(before.all { original -> current.entries.any { it === original.entry } })
    }

    private fun assertRejected(current: Transaction, request: UpdateTransactionRequest, errorCode: ErrorCode) {
        val before = header(current)
        val originalEntries = current.entries.map(::entryState)

        val exception = assertThrows(GrimaultException::class.java) { service.update(100L, request) }

        assertEquals(errorCode, exception.errorCode)
        assertEquals(before, header(current))
        assertEntriesUnchanged(originalEntries, current)
    }

    private fun assertRebuilt(current: Transaction, oldEntries: List<LedgerEntry>) {
        assertEquals(2, current.entries.size)
        for (entry in current.entries) {
            assertTrue(oldEntries.none { it === entry }, "양쪽 분개가 모두 교체되어야 한다")
            assertSame(current, entry.transaction)
        }
    }

    private fun assertBalanced(current: Transaction) {
        assertEquals(2, current.entries.size)
        assertEquals(0, current.entries.sumOf { it.amount }.signum(), "분개 합계")
    }

    private fun assertCategorizedPair(
        current: Transaction,
        amount: BigDecimal,
        account: Account,
        item: CategoryItem,
        debitType: LedgerEntryType,
        creditType: LedgerEntryType,
    ) {
        if (current.type == SPENDING) {
            assertPair(current, amount, debitType, creditType, null, account, debitItem = item)
        } else {
            assertPair(current, amount, debitType, creditType, account, null, creditItem = item)
        }
    }

    private fun assertPair(
        current: Transaction,
        amount: BigDecimal,
        debitType: LedgerEntryType,
        creditType: LedgerEntryType,
        debitAccount: Account?,
        creditAccount: Account?,
        debitItem: CategoryItem? = null,
        creditItem: CategoryItem? = null,
    ) {
        assertBalanced(current)
        assertEntry(current.debit, amount, debitType, debitAccount, debitItem)
        assertEntry(current.credit, amount.negate(), creditType, creditAccount, creditItem)
    }

    private fun assertEntry(
        entry: LedgerEntry,
        amount: BigDecimal,
        type: LedgerEntryType,
        account: Account?,
        item: CategoryItem?,
    ) {
        assertEquals(type, entry.entryType)
        assertSame(account, entry.account)
        assertSame(item, entry.categoryItem)
        assertEquals(0, amount.compareTo(entry.amount), "분개 부호 및 금액")
    }

    private fun assertResponse(current: Transaction, response: TransactionResponse, amount: BigDecimal) {
        assertEquals(current.id, response.id)
        assertEquals(current.type, response.type)
        assertEquals(current.transactionDate, response.date)
        assertEquals(current.description, response.description)
        assertEquals(current.tags, response.tags)
        assertEquals(0, amount.compareTo(response.amount), "응답 금액")
        assertTrue(response.amount.signum() > 0)
        assertEquals(if (current.type == SPENDING) current.paymentMethod else null, response.paymentMethod)
        assertEquals(current.type == SPENDING && current.isWaste, response.isWaste)
        assertEquals(if (current.type == TRANSFER) null else current.merchant, response.merchant)

        if (current.type == TRANSFER) {
            val source = requireNotNull(current.credit.account)
            val target = requireNotNull(current.debit.account)
            assertEquals(
                TransferMetadata(requireNotNull(source.id), source.name, requireNotNull(target.id), target.name),
                response.transferMetadata,
            )
            assertNull(response.accountId)
            assertNull(response.accountName)
            assertNull(response.categoryItemId)
            assertNull(response.categoryLabel)
        } else {
            val account = requireNotNull(current.entries.single { it.account != null }.account)
            val item = requireNotNull(current.entries.single { it.categoryItem != null }.categoryItem)
            assertEquals(account.id, response.accountId)
            assertEquals(account.name, response.accountName)
            assertEquals(item.id, response.categoryItemId)
            assertEquals("${item.category.name}>${item.name}", response.categoryLabel)
            assertNull(response.transferMetadata)
        }
    }

    companion object {
        @JvmStatic
        fun disallowedFields(): Stream<Arguments> {
            val transferFields = listOf("sourceAccountId", "targetAccountId")
            val spendingOnlyFields = listOf("paymentMethod", "isWaste")
            val fieldsByType = mapOf(
                SPENDING to transferFields,
                INCOME_RECEIPT to transferFields + spendingOnlyFields,
                TRANSFER to listOf("accountId", "categoryItemId", "merchant") + spendingOnlyFields,
                REFUND to transferFields + spendingOnlyFields,
            )
            return fieldsByType.flatMap { (type, fields) ->
                fields.flatMap { field ->
                    listOf(Arguments.of(type, field, false), Arguments.of(type, field, true))
                }
            }.stream()
        }
    }
}
