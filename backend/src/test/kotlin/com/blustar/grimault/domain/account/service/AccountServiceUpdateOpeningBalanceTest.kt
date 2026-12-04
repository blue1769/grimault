package com.blustar.grimault.domain.account.service

import com.blustar.grimault.domain.account.dto.UpdateAccountRequest
import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.entity.AccountSubtype
import com.blustar.grimault.domain.account.entity.AccountType
import com.blustar.grimault.domain.account.repository.AccountQueryRepository
import com.blustar.grimault.domain.account.repository.AccountRepository
import com.blustar.grimault.domain.ledger.service.OpeningBalanceService
import com.blustar.grimault.global.error.ErrorCode
import com.blustar.grimault.global.error.GrimaultException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.LocalDate

class AccountServiceUpdateOpeningBalanceTest {

    private val repository = mockk<AccountRepository>()
    private val queryRepository = mockk<AccountQueryRepository>()
    private val openingBalanceService = mockk<OpeningBalanceService>()
    private val service = AccountService(repository, queryRepository, openingBalanceService)

    @Test
    fun `기초 잔액을 수정하지 않으면 기존 금액을 반환한다`() {
        // Arrange
        val account = Account(
            id = 1,
            name = "은행 계정",
            type = AccountType.ASSET,
            subtype = AccountSubtype.BANK,
            openingDate = LocalDate.of(2026, 12, 1),
        )
        val amount = BigDecimal("123456.78")
        val request = UpdateAccountRequest(name = "수정 계정")
        every { repository.findByIdForUpdate(1) } returns account
        every { openingBalanceService.find(1) } returns amount

        // Act
        val response = service.update(1, request)

        // Assert
        assertEquals("수정 계정", account.name)
        assertEquals(amount, response.openingBalance)
        verify(exactly = 0) { openingBalanceService.set(any(), any()) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["0", "123456.78"])
    fun `비활성 계정의 기초 잔액 변경을 거부한다`(amount: String) {
        // Arrange
        val account = Account(
            id = 1,
            name = "은행 계정",
            type = AccountType.ASSET,
            subtype = AccountSubtype.BANK,
            openingDate = LocalDate.of(2026, 12, 1),
            isActive = false,
        )
        val request = UpdateAccountRequest(openingBalance = BigDecimal(amount))
        every { repository.findByIdForUpdate(1) } returns account

        // Act
        val exception = assertThrows(GrimaultException::class.java) {
            service.update(1, request)
        }

        // Assert
        assertEquals(ErrorCode.INACTIVE_ACCOUNT_UPDATE, exception.errorCode)
        verify(exactly = 0) { openingBalanceService.set(any(), any()) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["0", "123456.78"])
    fun `EQUITY 계정의 기초 잔액 변경을 거부한다`(amount: String) {
        // Arrange
        val account = Account(
            id = 10,
            name = "CAPITAL",
            type = AccountType.EQUITY,
            subtype = AccountSubtype.CAPITAL,
            openingDate = LocalDate.of(2026, 12, 1),
        )
        val request = UpdateAccountRequest(openingBalance = BigDecimal(amount))
        every { repository.findByIdForUpdate(10) } returns account

        // Act
        val exception = assertThrows(GrimaultException::class.java) {
            service.update(10, request)
        }

        // Assert
        assertEquals(ErrorCode.INVALID_ACCOUNT_UPDATE, exception.errorCode)
        verify(exactly = 0) { openingBalanceService.set(any(), any()) }
    }
}
