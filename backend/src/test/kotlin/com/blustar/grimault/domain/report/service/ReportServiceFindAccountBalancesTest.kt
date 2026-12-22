package com.blustar.grimault.domain.report.service

import com.blustar.grimault.domain.account.entity.AccountType.ASSET
import com.blustar.grimault.domain.account.entity.AccountType.LIABILITY
import com.blustar.grimault.domain.report.dto.AccountBalanceResponse
import com.blustar.grimault.domain.report.projection.AccountBalanceProjection
import com.blustar.grimault.domain.report.repository.ReportQueryRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.LocalDate

class ReportServiceFindAccountBalancesTest {

    private val repository = mockk<ReportQueryRepository>()
    private val service = ReportService(repository)

    @ParameterizedTest
    @ValueSource(strings = ["2000-01-01", "2099-12-31"])
    fun `기준일을 변경 없이 전달하고 계정별 누적 잔액 응답을 구성한다`(asOfDate: LocalDate) {
        // Arrange
        val expectedBalances = listOf(
            AccountBalanceResponse(3, "신한은행", ASSET, "1500000.25".toBigDecimal()),
            AccountBalanceResponse(7, "신한카드", LIABILITY, "-350000.50".toBigDecimal()),
            AccountBalanceResponse(1, "현금", ASSET, "-5000.75".toBigDecimal()),
            AccountBalanceResponse(5, "현대카드", LIABILITY, "10000.50".toBigDecimal()),
            AccountBalanceResponse(2, "국민은행", ASSET, 0.toBigDecimal()),
        )
        fun projection(response: AccountBalanceResponse) = object : AccountBalanceProjection {
            override val accountId = response.accountId
            override val accountName = response.accountName
            override val type = response.type
            override val balance = response.balance
        }
        every { repository.findAccountBalances(asOfDate) } returns expectedBalances.map(::projection)

        // Act
        val balances = service.findAccountBalances(asOfDate)

        // Assert
        verify { repository.findAccountBalances(asOfDate) }
        assertEquals(expectedBalances, balances)
    }

    @Test
    fun `조회 대상 계정이 없으면 빈 목록을 반환한다`() {
        // Arrange
        val asOfDate = LocalDate.of(2000, 1, 1)
        every { repository.findAccountBalances(asOfDate) } returns emptyList()

        // Act
        val balances = service.findAccountBalances(asOfDate)

        // Assert
        verify { repository.findAccountBalances(asOfDate) }
        assertTrue(balances.isEmpty())
    }
}
