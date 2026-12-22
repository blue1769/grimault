package com.blustar.grimault.domain.report.service

import com.blustar.grimault.domain.ledger.entity.LedgerEntryType.EXPENSE
import com.blustar.grimault.domain.ledger.entity.LedgerEntryType.REVENUE
import com.blustar.grimault.domain.report.dto.PeriodReportResponse
import com.blustar.grimault.domain.report.entity.ReportPeriodUnit
import com.blustar.grimault.domain.report.entity.ReportPeriodUnit.MONTH
import com.blustar.grimault.domain.report.projection.PeriodReportProjection
import com.blustar.grimault.domain.report.repository.ReportQueryRepository
import com.blustar.grimault.global.error.ErrorCode.INVALID_TRANSACTION_DATE_RANGE
import com.blustar.grimault.global.error.GrimaultException
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDate

class ReportServiceFindPeriodReportsTest {

    private val repository = mockk<ReportQueryRepository>()
    private val service = ReportService(repository)

    @ParameterizedTest
    @CsvSource(
        "MONTH, 2026-01-01, 2026-03-31, 2026-01, 2026-02, 2026-03",
        "YEAR, 2024-01-01, 2026-12-31, 2024, 2025, 2026",
    )
    fun `수입과 지출에 해당하는 분개 유형 및 집계 단위로 조회하고 응답을 구성한다`(
        unit: ReportPeriodUnit,
        startDate: LocalDate,
        endDate: LocalDate,
        firstPeriod: String,
        secondPeriod: String,
        thirdPeriod: String,
    ) {
        // Arrange
        val expectedExpenses = listOf(
            PeriodReportResponse(firstPeriod, "30000.25".toBigDecimal()),
            PeriodReportResponse(secondPeriod, 0.toBigDecimal()),
            PeriodReportResponse(thirdPeriod, "-5000.50".toBigDecimal()),
        )
        val expectedRevenues = listOf(
            PeriodReportResponse(firstPeriod, "100000.75".toBigDecimal()),
            PeriodReportResponse(secondPeriod, 0.toBigDecimal()),
            PeriodReportResponse(thirdPeriod, 50000.toBigDecimal()),
        )
        fun projection(report: PeriodReportResponse) = object : PeriodReportProjection {
            override val period = report.period
            override val amount = report.amount
        }
        every { repository.findByPeriod(EXPENSE, startDate, endDate, unit) } returns
            expectedExpenses.map(::projection)
        every { repository.findByPeriod(REVENUE, startDate, endDate, unit) } returns
            expectedRevenues.map(::projection)

        // Act
        val expenses = service.findExpensesByPeriod(startDate, endDate, unit)
        val revenues = service.findIncomeByPeriod(startDate, endDate, unit)

        // Assert
        verify { repository.findByPeriod(EXPENSE, startDate, endDate, unit) }
        verify { repository.findByPeriod(REVENUE, startDate, endDate, unit) }
        assertEquals(expectedExpenses, expenses)
        assertEquals(expectedRevenues, revenues)
    }

    @Test
    fun `시작일과 종료일이 동일하면 조회를 허용한다`() {
        // Arrange
        val date = LocalDate.of(2026, 3, 15)
        val expense = object : PeriodReportProjection {
            override val period = "2026-03"
            override val amount = "12345.67".toBigDecimal()
        }
        every { repository.findByPeriod(EXPENSE, date, date, MONTH) } returns listOf(expense)

        // Act
        val reports = service.findExpensesByPeriod(date, date, MONTH)

        // Assert
        verify { repository.findByPeriod(EXPENSE, date, date, MONTH) }
        assertEquals(PeriodReportResponse(expense.period, expense.amount), reports.single())
    }

    @Test
    fun `시작일이 종료일보다 늦으면 예외를 발생시킨다`() {
        // Arrange
        val invalidStart = LocalDate.of(2026, 8, 31)
        val invalidEnd = LocalDate.of(2026, 8, 1)

        // Act
        val expenseError = assertThrows(GrimaultException::class.java) {
            service.findExpensesByPeriod(invalidStart, invalidEnd, MONTH)
        }
        val incomeError = assertThrows(GrimaultException::class.java) {
            service.findIncomeByPeriod(invalidStart, invalidEnd, MONTH)
        }

        // Assert
        assertEquals(INVALID_TRANSACTION_DATE_RANGE, expenseError.errorCode)
        assertEquals(INVALID_TRANSACTION_DATE_RANGE, incomeError.errorCode)
        verify { repository wasNot Called }
    }
}
