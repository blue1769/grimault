package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.entity.AccountSubtype
import com.blustar.grimault.domain.account.entity.AccountType
import com.blustar.grimault.domain.category.entity.Category
import com.blustar.grimault.domain.category.entity.CategoryItem
import com.blustar.grimault.domain.category.entity.CategoryType
import com.blustar.grimault.domain.ledger.dto.TransactionCursor
import com.blustar.grimault.domain.ledger.dto.TransferMetadata
import com.blustar.grimault.domain.ledger.entity.LedgerEntry
import com.blustar.grimault.domain.ledger.entity.LedgerEntryType
import com.blustar.grimault.domain.ledger.entity.Transaction
import com.blustar.grimault.domain.ledger.entity.TransactionType
import com.blustar.grimault.domain.ledger.repository.TransactionQueryRepository
import com.blustar.grimault.global.error.ErrorCode
import com.blustar.grimault.global.error.GrimaultException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.data.domain.Sort.Direction.ASC
import org.springframework.data.domain.Sort.Direction.DESC
import java.time.LocalDate

class TransactionServiceFindAllTest {
    private val repository = mockk<TransactionQueryRepository>()
    private val service = TransactionService(mockk(), mockk(), mockk(), repository)
    private val start = LocalDate.of(2026, 1, 1)
    private val end = LocalDate.of(2026, 1, 31)
    private val date = LocalDate.of(2026, 1, 15)
    private val bank = Account(1, "통장", AccountType.ASSET, AccountSubtype.BANK, start)
    private val expense = Category(1, CategoryType.EXPENSE, "식비", sortOrder = 1)
    private val meal = CategoryItem(11, expense, "외식", sortOrder = 1)

    // find-transactions.md
    @Test
    fun `거래 유형 필터를 생략하면 전체 거래 유형을 조회한다`() {
        every { repository.findAll(start, end, ASC, 2, emptyList(), null, null, null, null) } returns listOf(spending(7))

        val result = service.findAll(start, end, ASC, 2, null, null, null, null, null)

        assertEquals(listOf(7L), result.content.map { it.id })
        verify { repository.findAll(start, end, ASC, 2, emptyList(), null, null, null, null) }
    }

    @Test
    fun `복수의 거래 유형을 정규화하여 조회한다`() {
        val types = listOf(" spending ", "income_receipt", "TRANSFER", "Refund", "opening_balance")
        val expected = listOf(
            TransactionType.SPENDING,
            TransactionType.INCOME_RECEIPT,
            TransactionType.TRANSFER,
            TransactionType.REFUND,
            TransactionType.OPENING_BALANCE,
        )
        val cursor = TransactionCursor(date, 9L)
        every { repository.findAll(start, end, DESC, 7, expected, "점심", 1, 11, cursor) } returns emptyList()

        service.findAll(start, end, DESC, 7, types, "점심", 1, 11, cursor)

        verify { repository.findAll(start, end, DESC, 7, expected, "점심", 1, 11, cursor) }
    }

    @Test
    fun `조회된 거래를 유형에 따른 응답 객체로 변환한다`() {
        val cash = Account(2, "현금", AccountType.ASSET, AccountSubtype.CASH, start)
        val capital = Account(3, "자본", AccountType.EQUITY, AccountSubtype.CAPITAL, start)
        val income = Category(2, CategoryType.INCOME, "소득", sortOrder = 2)
        val salary = CategoryItem(12, income, "급여", sortOrder = 1)
        val opening = Transaction(8L, start, TransactionType.OPENING_BALANCE, description = "기초 잔액").apply {
            entries += LedgerEntry(
                transaction = this,
                account = bank,
                categoryItem = null,
                amount = 50000.toBigDecimal(),
                entryType = LedgerEntryType.ASSET,
            )
            entries += LedgerEntry(
                transaction = this,
                account = capital,
                categoryItem = null,
                amount = (-50000).toBigDecimal(),
                entryType = LedgerEntryType.EQUITY,
            )
        }
        val receipt = Transaction(3L, start.plusDays(2), TransactionType.INCOME_RECEIPT, description = "월급").apply {
            entries += LedgerEntry(
                transaction = this,
                account = bank,
                categoryItem = null,
                amount = 30000.toBigDecimal(),
                entryType = LedgerEntryType.ASSET,
            )
            entries += LedgerEntry(
                transaction = this,
                account = null,
                categoryItem = salary,
                amount = (-30000).toBigDecimal(),
                entryType = LedgerEntryType.REVENUE,
            )
        }
        val transfer = Transaction(9L, date.plusDays(1), TransactionType.TRANSFER, description = "출금").apply {
            entries += LedgerEntry(
                transaction = this,
                account = cash,
                categoryItem = null,
                amount = 10000.toBigDecimal(),
                entryType = LedgerEntryType.ASSET,
            )
            entries += LedgerEntry(
                transaction = this,
                account = bank,
                categoryItem = null,
                amount = (-10000).toBigDecimal(),
                entryType = LedgerEntryType.ASSET,
            )
        }
        val refund = Transaction(5L, end, TransactionType.REFUND, description = "환불").apply {
            entries += LedgerEntry(
                transaction = this,
                account = bank,
                categoryItem = null,
                amount = 2000.toBigDecimal(),
                entryType = LedgerEntryType.ASSET,
            )
            entries += LedgerEntry(
                transaction = this,
                account = null,
                categoryItem = meal,
                amount = (-2000).toBigDecimal(),
                entryType = LedgerEntryType.EXPENSE,
            )
        }
        val transactions = listOf(opening, receipt, spending(6), transfer, refund)
        every { repository.findAll(start, end, ASC, 5, emptyList(), null, null, null, null) } returns transactions

        val result = service.findAll(start, end, ASC, 5, null, null, null, null, null)

        val rows = result.content
        assertEquals(transactions.map { it.id }, rows.map { it.id })
        assertEquals(transactions.map { it.type }, rows.map { it.type })
        assertEquals(transactions.map { it.transactionDate }, rows.map { it.date })
        assertEquals(transactions.map { it.debit.amount }, rows.map { it.amount })
        assertEquals(listOf(1, 1, 1, null, 1), rows.map { it.accountId })
        assertEquals(listOf("통장", "통장", "통장", null, "통장"), rows.map { it.accountName })
        assertEquals(listOf(null, 12, 11, null, 11), rows.map { it.categoryItemId })
        assertEquals(listOf(null, "소득>급여", "식비>외식", null, "식비>외식"), rows.map { it.categoryLabel })
        val metadata = TransferMetadata(1, "통장", 2, "현금")
        assertEquals(listOf(null, null, null, metadata, null), rows.map { it.transferMetadata })
        assertFalse(result.hasNext)
    }

    @Test
    fun `추가 거래가 존재하면 마지막 반환 거래를 기준으로 Cursor를 생성한다`() {
        val transactions = listOf(spending(3), spending(7), spending(9))
        every { repository.findAll(start, end, ASC, 2, emptyList(), null, null, null, null) } returns transactions

        val result = service.findAll(start, end, ASC, 2, null, null, null, null, null)

        assertEquals(listOf(3L, 7L), result.content.map { it.id })
        assertTrue(result.hasNext)
        assertEquals(TransactionCursor(date, 7L), result.nextCursor)
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 1, 2])
    fun `추가 거래가 존재하지 않으면 다음 페이지 Cursor를 생성하지 않는다`(count: Int) {
        val transactions = List(count) { spending(it + 1L) }
        every { repository.findAll(start, end, ASC, 2, emptyList(), null, null, null, null) } returns transactions

        val result = service.findAll(start, end, ASC, 2, null, null, null, null, null)

        assertEquals(transactions.map { it.id }, result.content.map { it.id })
        assertFalse(result.hasNext)
        assertNull(result.nextCursor)
    }

    // find-transactions-invalid.md
    @Test
    fun `시작일이 종료일보다 늦으면 조회할 수 없다`() {
        val exception = assertThrows(GrimaultException::class.java) {
            service.findAll(end, start, ASC, 2, null, null, null, null, null)
        }

        assertEquals(ErrorCode.INVALID_TRANSACTION_DATE_RANGE, exception.errorCode)
        verify(exactly = 0) { repository.findAll(any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("invalidTypes")
    fun `유효하지 않은 거래 유형이 포함되면 조회할 수 없다`(types: List<String>) {
        val exception = assertThrows(GrimaultException::class.java) {
            service.findAll(start, end, ASC, 2, types, null, null, null, null)
        }

        assertEquals(ErrorCode.INVALID_TRANSACTION_TYPE, exception.errorCode)
        verify(exactly = 0) { repository.findAll(any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `명시적으로 전달된 거래 유형 목록이 비어 있으면 조회할 수 없다`() {
        val exception = assertThrows(GrimaultException::class.java) {
            service.findAll(start, end, ASC, 2, emptyList(), null, null, null, null)
        }

        assertEquals(ErrorCode.INVALID_TRANSACTION_TYPE, exception.errorCode)
        verify(exactly = 0) { repository.findAll(any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @ValueSource(longs = [0L, -1L])
    fun `Cursor의 거래 ID가 양수가 아니면 조회할 수 없다`(id: Long) {
        val cursor = TransactionCursor(date, id)

        val exception = assertThrows(GrimaultException::class.java) {
            service.findAll(start, end, ASC, 2, null, null, null, null, cursor)
        }

        assertEquals(ErrorCode.INVALID_TRANSACTION_CURSOR, exception.errorCode)
        verify(exactly = 0) { repository.findAll(any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["2025-12-31", "2026-02-01"])
    fun `Cursor의 거래일이 조회 기간을 벗어나면 조회할 수 없다`(cursorDate: LocalDate) {
        val cursor = TransactionCursor(cursorDate, 1L)

        val exception = assertThrows(GrimaultException::class.java) {
            service.findAll(start, end, ASC, 2, null, null, null, null, cursor)
        }

        assertEquals(ErrorCode.INVALID_TRANSACTION_CURSOR, exception.errorCode)
        verify(exactly = 0) { repository.findAll(any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    private fun spending(id: Long): Transaction =
        Transaction(id, date, TransactionType.SPENDING, description = "점심").apply {
            entries += LedgerEntry(
                transaction = this,
                account = null,
                categoryItem = meal,
                amount = 8000.toBigDecimal(),
                entryType = LedgerEntryType.EXPENSE,
            )
            entries += LedgerEntry(
                transaction = this,
                account = bank,
                categoryItem = null,
                amount = (-8000).toBigDecimal(),
                entryType = LedgerEntryType.ASSET,
            )
        }

    companion object {
        @JvmStatic
        fun invalidTypes() = listOf(
            listOf("UNKNOWN"),
            listOf("SPENDING", "UNKNOWN"),
            listOf(""),
            listOf(" "),
            listOf("SPENDING", ""),
        )
    }
}
