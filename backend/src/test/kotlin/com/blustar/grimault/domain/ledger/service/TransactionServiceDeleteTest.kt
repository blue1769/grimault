package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.account.repository.AccountRepository
import com.blustar.grimault.domain.category.repository.CategoryItemRepository
import com.blustar.grimault.domain.ledger.entity.Transaction
import com.blustar.grimault.domain.ledger.entity.TransactionType
import com.blustar.grimault.domain.ledger.repository.TransactionQueryRepository
import com.blustar.grimault.domain.ledger.repository.TransactionRepository
import com.blustar.grimault.global.error.ErrorCode
import com.blustar.grimault.global.error.GrimaultException
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.LocalDate

class TransactionServiceDeleteTest {
    private val accountRepository = mockk<AccountRepository>()
    private val categoryItemRepository = mockk<CategoryItemRepository>()
    private val transactionRepository = mockk<TransactionRepository>()
    private val transactionQueryRepository = mockk<TransactionQueryRepository>()
    private val service = TransactionService(accountRepository, categoryItemRepository, transactionRepository, transactionQueryRepository)

    // delete-transaction.md
    @Test
    fun `일반 거래를 삭제한다`() {
        val id = 1L
        val transaction = Transaction(
            id = id,
            transactionDate = LocalDate.of(2026, 1, 7),
            type = TransactionType.SPENDING,
            description = "일반 거래",
        )
        every { transactionRepository.findByIdForUpdate(id) } returns transaction
        justRun { transactionRepository.delete(refEq(transaction)) }

        assertDoesNotThrow { service.delete(id) }

        verify(exactly = 1) { transactionRepository.delete(refEq(transaction)) }
    }

    // invalid-delete-transaction.md
    @Test
    fun `기초 잔액 거래의 삭제를 거부한다`() {
        val id = 1L
        val transaction = Transaction(
            id = id,
            transactionDate = LocalDate.of(2026, 1, 7),
            type = TransactionType.OPENING_BALANCE,
            description = "기초 잔액",
        )
        every { transactionRepository.findByIdForUpdate(id) } returns transaction

        val exception = assertThrows(GrimaultException::class.java) { service.delete(id) }

        assertEquals(ErrorCode.OPENING_BALANCE_DELETION_NOT_ALLOWED, exception.errorCode)
        verify(exactly = 0) { transactionRepository.delete(any()) }
    }

    @Test
    fun `존재하지 않는 거래의 삭제를 거부한다`() {
        val id = 1L
        every { transactionRepository.findByIdForUpdate(id) } returns null

        val exception = assertThrows(GrimaultException::class.java) { service.delete(id) }

        assertEquals(ErrorCode.TRANSACTION_NOT_FOUND, exception.errorCode)
        verify(exactly = 0) { transactionRepository.delete(any()) }
    }
}
