package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.account.repository.AccountRepository
import com.blustar.grimault.domain.ledger.repository.LedgerEntryRepository
import com.blustar.grimault.domain.ledger.repository.TransactionRepository
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import com.blustar.grimault.domain.ledger.projection.OpeningBalanceProjection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class OpeningBalanceServiceFindAllTest {

    private val accountRepository = mockk<AccountRepository>()
    private val transactionRepository = mockk<TransactionRepository>()
    private val ledgerEntryRepository = mockk<LedgerEntryRepository>()
    private val service = OpeningBalanceService(accountRepository, transactionRepository, ledgerEntryRepository)

    @Test
    fun `요청한 모든 계정의 기초 잔액을 반환한다`() {
        // Arrange
        val accountIds = listOf(1, 2, 3)
        val first = object : OpeningBalanceProjection {
            override val accountId = 1
            override val amount = BigDecimal("123456.78")
        }
        val second = object : OpeningBalanceProjection {
            override val accountId = 2
            override val amount = BigDecimal("234567.89")
        }
        every { ledgerEntryRepository.findOpeningBalances(accountIds) } returns listOf(first, second)

        // Act
        val balances = service.findAll(accountIds)

        // Assert
        assertEquals(mapOf(1 to first.amount, 2 to second.amount, 3 to BigDecimal.ZERO), balances)
    }
}
