package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.account.repository.AccountRepository
import com.blustar.grimault.domain.ledger.repository.LedgerEntryRepository
import com.blustar.grimault.domain.ledger.repository.TransactionRepository
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.entity.AccountSubtype
import com.blustar.grimault.domain.account.entity.AccountType
import com.blustar.grimault.domain.ledger.entity.LedgerEntry
import com.blustar.grimault.domain.ledger.entity.LedgerEntryType
import com.blustar.grimault.domain.ledger.entity.Transaction
import com.blustar.grimault.domain.ledger.entity.TransactionType
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDate

class OpeningBalanceServiceSetTest {

    private val accountRepository = mockk<AccountRepository>()
    private val transactionRepository = mockk<TransactionRepository>()
    private val ledgerEntryRepository = mockk<LedgerEntryRepository>()
    private val service = OpeningBalanceService(accountRepository, transactionRepository, ledgerEntryRepository)

    @ParameterizedTest
    @CsvSource("ASSET, BANK, 1", "LIABILITY, LOAN, -1")
    fun `양수 금액으로 신규 기초 잔액 거래를 생성한다`(
        type: AccountType,
        subtype: AccountSubtype,
        sign: Long,
    ) {
        // Arrange
        val openingDate = LocalDate.of(2026, 12, 1)
        val account = Account(
            id = 1,
            name = "금융 계정",
            type = type,
            subtype = subtype,
            openingDate = openingDate,
        )
        val capital = Account(
            id = 10,
            name = "CAPITAL",
            type = AccountType.EQUITY,
            subtype = AccountSubtype.CAPITAL,
            openingDate = openingDate,
        )
        val amount = BigDecimal("123456.78")
        val saved = slot<Transaction>()
        every { transactionRepository.findOpeningBalance(1) } returns null
        every { accountRepository.findCapitalAccount() } returns capital
        every { transactionRepository.save(capture(saved)) } answers { firstArg() }

        // Act
        val result = service.set(account, amount)

        // Assert
        assertEquals(amount, result)
        verify(exactly = 1) { transactionRepository.save(any()) }
        val transaction = saved.captured
        assertNull(transaction.id)
        assertEquals(TransactionType.OPENING_BALANCE, transaction.type)
        assertEquals(openingDate, transaction.transactionDate)
        assertEquals("기초 잔액", transaction.description)
        assertEntries(transaction, account, capital, amount.multiply(BigDecimal.valueOf(sign)))
    }

    @Test
    fun `동일한 금액을 설정하면 기존 거래와 분개를 유지한다`() {
        // Arrange
        val openingDate = LocalDate.of(2026, 12, 1)
        val account = Account(
            id = 1,
            name = "금융 계정",
            type = AccountType.ASSET,
            subtype = AccountSubtype.BANK,
            openingDate = openingDate,
        )
        val capital = Account(
            id = 10,
            name = "CAPITAL",
            type = AccountType.EQUITY,
            subtype = AccountSubtype.CAPITAL,
            openingDate = openingDate,
        )
        val transaction = Transaction(
            id = 100,
            transactionDate = openingDate,
            type = TransactionType.OPENING_BALANCE,
            description = "기초 잔액",
        )
        val currentAmount = BigDecimal("100.00")
        transaction.entries.addAll(
            listOf(
                LedgerEntry(
                    transaction = transaction,
                    account = account,
                    categoryItem = null,
                    amount = currentAmount,
                    entryType = LedgerEntryType.ASSET,
                ),
                LedgerEntry(
                    transaction = transaction,
                    account = capital,
                    categoryItem = null,
                    amount = currentAmount.negate(),
                    entryType = LedgerEntryType.EQUITY,
                ),
            ),
        )
        every { transactionRepository.findOpeningBalance(1) } returns transaction
        val originalEntries = transaction.entries.toList()
        val originalHeader = transactionHeader(transaction)

        // Act
        val result = service.set(account, BigDecimal("100"))

        // Assert
        assertEquals(0, BigDecimal("100").compareTo(result))
        assertEquals(originalHeader, transactionHeader(transaction))
        assertEquals(2, transaction.entries.size)
        assertSame(originalEntries[0], transaction.entries[0])
        assertSame(originalEntries[1], transaction.entries[1])
        assertEquals(currentAmount, transaction.entries[0].amount)
        assertEquals(currentAmount.negate(), transaction.entries[1].amount)
        verify(exactly = 0) { accountRepository.findCapitalAccount() }
        verify(exactly = 0) { transactionRepository.save(any()) }
        verify(exactly = 0) { transactionRepository.delete(any()) }
    }

    @ParameterizedTest
    @CsvSource("ASSET, BANK, 1", "LIABILITY, LOAN, -1")
    fun `다른 양수 금액을 설정하면 기존 거래를 유지하고 분개를 교체한다`(
        type: AccountType,
        subtype: AccountSubtype,
        sign: Long,
    ) {
        // Arrange
        val openingDate = LocalDate.of(2026, 12, 1)
        val account = Account(
            id = 1,
            name = "금융 계정",
            type = type,
            subtype = subtype,
            openingDate = openingDate,
        )
        val capital = Account(
            id = 10,
            name = "CAPITAL",
            type = AccountType.EQUITY,
            subtype = AccountSubtype.CAPITAL,
            openingDate = openingDate,
        )
        val transaction = Transaction(
            id = 100,
            transactionDate = openingDate.minusDays(1),
            type = TransactionType.OPENING_BALANCE,
            description = "기존 기초 잔액",
        )
        val currentAmount = BigDecimal("100.00")
        transaction.entries.addAll(
            listOf(
                LedgerEntry(
                    transaction = transaction,
                    account = account,
                    categoryItem = null,
                    amount = currentAmount.multiply(BigDecimal.valueOf(sign)),
                    entryType = LedgerEntryType.valueOf(type.name),
                ),
                LedgerEntry(
                    transaction = transaction,
                    account = capital,
                    categoryItem = null,
                    amount = currentAmount.multiply(BigDecimal.valueOf(-sign)),
                    entryType = LedgerEntryType.EQUITY,
                ),
            ),
        )
        every { transactionRepository.findOpeningBalance(1) } returns transaction
        val originalEntries = transaction.entries.toList()
        val originalHeader = transactionHeader(transaction)
        val amount = BigDecimal("234567.89")
        every { accountRepository.findCapitalAccount() } returns capital

        // Act
        val result = service.set(account, amount)

        // Assert
        assertEquals(amount, result)
        assertEquals(originalHeader, transactionHeader(transaction))
        assertTrue(transaction.entries.none { entry -> originalEntries.any { it === entry } })
        assertEntries(transaction, account, capital, amount.multiply(BigDecimal.valueOf(sign)))
        verify(exactly = 0) { transactionRepository.save(any()) }
        verify(exactly = 0) { transactionRepository.delete(any()) }
    }

    @Test
    fun `기존 기초 잔액을 0원으로 설정하면 거래를 삭제한다`() {
        // Arrange
        val openingDate = LocalDate.of(2026, 12, 1)
        val account = Account(
            id = 1,
            name = "금융 계정",
            type = AccountType.ASSET,
            subtype = AccountSubtype.BANK,
            openingDate = openingDate,
        )
        val capital = Account(
            id = 10,
            name = "CAPITAL",
            type = AccountType.EQUITY,
            subtype = AccountSubtype.CAPITAL,
            openingDate = openingDate,
        )
        val transaction = Transaction(
            id = 100,
            transactionDate = openingDate,
            type = TransactionType.OPENING_BALANCE,
            description = "기초 잔액",
        )
        val currentAmount = BigDecimal("100.00")
        transaction.entries.addAll(
            listOf(
                LedgerEntry(
                    transaction = transaction,
                    account = account,
                    categoryItem = null,
                    amount = currentAmount,
                    entryType = LedgerEntryType.ASSET,
                ),
                LedgerEntry(
                    transaction = transaction,
                    account = capital,
                    categoryItem = null,
                    amount = currentAmount.negate(),
                    entryType = LedgerEntryType.EQUITY,
                ),
            ),
        )
        every { transactionRepository.findOpeningBalance(1) } returns transaction
        every { transactionRepository.delete(transaction) } returns Unit

        // Act
        val result = service.set(account, BigDecimal.ZERO)

        // Assert
        assertEquals(BigDecimal.ZERO, result)
        verify(exactly = 1) { transactionRepository.delete(transaction) }
        verify(exactly = 0) { accountRepository.findCapitalAccount() }
        verify(exactly = 0) { transactionRepository.save(any()) }
    }

    @Test
    fun `기존 기초 잔액 거래가 없으면 0원 설정 시 거래를 생성하지 않는다`() {
        // Arrange
        val openingDate = LocalDate.of(2026, 12, 1)
        val account = Account(
            id = 1,
            name = "금융 계정",
            type = AccountType.ASSET,
            subtype = AccountSubtype.BANK,
            openingDate = openingDate,
        )
        every { transactionRepository.findOpeningBalance(1) } returns null

        // Act
        val result = service.set(account, BigDecimal.ZERO)

        // Assert
        assertEquals(BigDecimal.ZERO, result)
        verify(exactly = 0) { accountRepository.findCapitalAccount() }
        verify(exactly = 0) { transactionRepository.save(any()) }
        verify(exactly = 0) { transactionRepository.delete(any()) }
    }

    private fun assertEntries(
        transaction: Transaction,
        account: Account,
        capital: Account,
        accountAmount: BigDecimal,
    ) {
        assertEquals(2, transaction.entries.size)
        val financialEntry = transaction.entries.single { it.account === account }
        val capitalEntry = transaction.entries.single { it.account === capital }
        assertEquals(accountAmount, financialEntry.amount)
        assertEquals(accountAmount.negate(), capitalEntry.amount)
        assertEquals(LedgerEntryType.valueOf(account.type.name), financialEntry.entryType)
        assertEquals(LedgerEntryType.EQUITY, capitalEntry.entryType)
        assertEquals(0, transaction.entries.sumOf { it.amount }.signum())
    }

    private fun transactionHeader(transaction: Transaction) = listOf(
        transaction.id,
        transaction.type,
        transaction.transactionDate,
        transaction.description,
        transaction.merchant,
        transaction.paymentMethod,
        transaction.tags,
        transaction.isWaste,
        transaction.createdAt,
    )
}
