package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.entity.AccountSubtype
import com.blustar.grimault.domain.account.entity.AccountType
import com.blustar.grimault.domain.category.entity.Category
import com.blustar.grimault.domain.category.entity.CategoryItem
import com.blustar.grimault.domain.category.entity.CategoryType
import com.blustar.grimault.domain.ledger.dto.TransactionResponse
import com.blustar.grimault.domain.ledger.entity.LedgerEntry
import com.blustar.grimault.domain.ledger.entity.LedgerEntryType
import com.blustar.grimault.domain.ledger.entity.Transaction
import com.blustar.grimault.domain.ledger.entity.TransactionType
import com.blustar.grimault.domain.ledger.repository.TransactionRepository
import com.blustar.grimault.global.error.ErrorCode
import com.blustar.grimault.global.error.GrimaultException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.util.Optional

class TransactionServiceFindByIdTest {
    private val transactionRepository = mockk<TransactionRepository>()
    private val service = TransactionService(mockk(), mockk(), transactionRepository, mockk())

    // find-transaction-by-id.md
    @Test
    fun `존재하는 거래를 조회하고 응답을 반환한다`() {
        val id = 7L
        val date = LocalDate.of(2026, 1, 15)
        val bank = Account(1, "통장", AccountType.ASSET, AccountSubtype.BANK, date)
        val expense = Category(1, CategoryType.EXPENSE, "식비", sortOrder = 1)
        val meal = CategoryItem(11, expense, "외식", sortOrder = 1)
        val amount = 8000.toBigDecimal()
        val transaction = Transaction(
            id = id,
            transactionDate = date,
            type = TransactionType.SPENDING,
            merchant = "식당",
            description = "점심",
            paymentMethod = "체크카드",
            tags = "외식",
            isWaste = true,
        ).apply {
            entries += LedgerEntry(
                transaction = this,
                account = null,
                categoryItem = meal,
                amount = amount,
                entryType = LedgerEntryType.EXPENSE,
            )
            entries += LedgerEntry(
                transaction = this,
                account = bank,
                categoryItem = null,
                amount = -amount,
                entryType = LedgerEntryType.ASSET,
            )
        }
        every { transactionRepository.findById(id) } returns Optional.of(transaction)
        val expected = TransactionResponse(
            id = id,
            type = TransactionType.SPENDING,
            date = date,
            amount = amount,
            merchant = transaction.merchant,
            description = transaction.description,
            accountId = bank.id,
            accountName = bank.name,
            categoryItemId = meal.id,
            categoryLabel = "식비>외식",
            transferMetadata = null,
            paymentMethod = transaction.paymentMethod,
            tags = transaction.tags,
            isWaste = true,
        )

        val result = service.findById(id)

        assertEquals(expected, result)
        verify(exactly = 1) { transactionRepository.findById(id) }
    }

    @Test
    fun `존재하지 않는 거래 조회 시 예외를 발생시킨다`() {
        val id = 9L
        every { transactionRepository.findById(id) } returns Optional.empty()

        val exception = assertThrows(GrimaultException::class.java) { service.findById(id) }

        assertEquals(ErrorCode.TRANSACTION_NOT_FOUND, exception.errorCode)
        verify(exactly = 1) { transactionRepository.findById(id) }
    }
}
