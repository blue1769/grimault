package com.blustar.grimault.domain.report.service

import com.blustar.grimault.domain.ledger.entity.LedgerEntryType.EXPENSE
import com.blustar.grimault.domain.ledger.entity.LedgerEntryType.REVENUE
import com.blustar.grimault.domain.report.dto.CategoryItemReportResponse
import com.blustar.grimault.domain.report.dto.CategoryReportResponse
import com.blustar.grimault.domain.report.projection.CategoryItemReportProjection
import com.blustar.grimault.domain.report.repository.ReportQueryRepository
import com.blustar.grimault.global.error.ErrorCode.INVALID_TRANSACTION_DATE_RANGE
import com.blustar.grimault.global.error.GrimaultException
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.LocalDate

class ReportServiceFindCategoryReportsTest {

    private val repository = mockk<ReportQueryRepository>()
    private val service = ReportService(repository)
    private val startDate = LocalDate.of(2026, 8, 1)
    private val endDate = LocalDate.of(2026, 8, 31)

    @Test
    fun `지출 집계 결과를 대·소분류 계층으로 구성한다`() {
        // Arrange
        val dining = object : CategoryItemReportProjection {
            override val categoryId = 1
            override val categoryName = "식비"
            override val categorySortOrder = 1
            override val categoryItemId = 10
            override val categoryItemName = "외식"
            override val categoryItemSortOrder = 10
            override val amount = 30000.toBigDecimal()
        }
        val cafe = object : CategoryItemReportProjection {
            override val categoryId = 1
            override val categoryName = "식비"
            override val categorySortOrder = 1
            override val categoryItemId = 11
            override val categoryItemName = "카페"
            override val categoryItemSortOrder = 11
            override val amount = 10000.toBigDecimal()
        }
        val transit = object : CategoryItemReportProjection {
            override val categoryId = 2
            override val categoryName = "교통"
            override val categorySortOrder = 2
            override val categoryItemId = 20
            override val categoryItemName = "대중교통"
            override val categoryItemSortOrder = 20
            override val amount = 5000.toBigDecimal()
        }
        every { repository.findByCategory(EXPENSE, startDate, endDate, null) } returns
            listOf(dining, cafe, transit)

        // Act
        val reports = service.findExpensesByCategory(startDate, endDate)

        // Assert
        assertEquals(
            listOf(
                CategoryReportResponse(
                    1, "식비", 40000.toBigDecimal(),
                    listOf(
                        CategoryItemReportResponse(10, "외식", 30000.toBigDecimal()),
                        CategoryItemReportResponse(11, "카페", 10000.toBigDecimal()),
                    ),
                ),
                CategoryReportResponse(
                    2, "교통", 5000.toBigDecimal(),
                    listOf(CategoryItemReportResponse(20, "대중교통", 5000.toBigDecimal())),
                ),
            ),
            reports,
        )
    }

    @Test
    fun `수입과 지출에 해당하는 분개 유형으로 조회한다`() {
        // Arrange
        val expense = object : CategoryItemReportProjection {
            override val categoryId = 1
            override val categoryName = "식비"
            override val categorySortOrder = 1
            override val categoryItemId = 10
            override val categoryItemName = "외식"
            override val categoryItemSortOrder = 10
            override val amount = 30000.toBigDecimal()
        }
        val income = object : CategoryItemReportProjection {
            override val categoryId = 3
            override val categoryName = "근로소득"
            override val categorySortOrder = 3
            override val categoryItemId = 30
            override val categoryItemName = "급여"
            override val categoryItemSortOrder = 30
            override val amount = 2000000.toBigDecimal()
        }
        every { repository.findByCategory(EXPENSE, startDate, endDate, null) } returns listOf(expense)
        every { repository.findByCategory(REVENUE, startDate, endDate, null) } returns listOf(income)

        // Act
        val expenses = service.findExpensesByCategory(startDate, endDate, null)
        val revenues = service.findIncomeByCategory(startDate, endDate, null)

        // Assert
        verify { repository.findByCategory(EXPENSE, startDate, endDate, null) }
        verify { repository.findByCategory(REVENUE, startDate, endDate, null) }
        assertEquals(
            CategoryReportResponse(
                1, "식비", expense.amount,
                listOf(CategoryItemReportResponse(10, "외식", expense.amount)),
            ),
            expenses.single(),
        )
        assertEquals(
            CategoryReportResponse(
                3, "근로소득", income.amount,
                listOf(CategoryItemReportResponse(30, "급여", income.amount)),
            ),
            revenues.single(),
        )
    }

    @ParameterizedTest
    @ValueSource(ints = [0, -5000])
    fun `순집계 금액이 0원 또는 음수여도 분류를 유지한다`(netAmount: Int) {
        // Arrange
        val expectedAmount = netAmount.toBigDecimal()
        val expense = object : CategoryItemReportProjection {
            override val categoryId = 1
            override val categoryName = "식비"
            override val categorySortOrder = 1
            override val categoryItemId = 10
            override val categoryItemName = "외식"
            override val categoryItemSortOrder = 10
            override val amount = expectedAmount
        }
        every { repository.findByCategory(EXPENSE, startDate, endDate, null) } returns listOf(expense)

        // Act
        val reports = service.findExpensesByCategory(startDate, endDate)

        // Assert
        val category = reports.single()
        assertEquals(expectedAmount, category.amount)
        assertEquals(expectedAmount, category.items.single().amount)
    }

    @Test
    fun `대분류 필터를 전달하고 조회 결과가 없으면 빈 목록을 반환한다`() {
        // Arrange
        every { repository.findByCategory(EXPENSE, startDate, endDate, 10) } returns emptyList()

        // Act
        val reports = service.findExpensesByCategory(startDate, endDate, categoryId = 10)

        // Assert
        verify { repository.findByCategory(EXPENSE, startDate, endDate, 10) }
        assertTrue(reports.isEmpty())
    }

    @Test
    fun `시작일이 종료일보다 늦으면 예외를 발생시킨다`() {
        // Arrange
        val invalidStart = LocalDate.of(2026, 8, 31)
        val invalidEnd = LocalDate.of(2026, 8, 1)

        // Act
        val expenseError = assertThrows(GrimaultException::class.java) {
            service.findExpensesByCategory(invalidStart, invalidEnd)
        }
        val incomeError = assertThrows(GrimaultException::class.java) {
            service.findIncomeByCategory(invalidStart, invalidEnd)
        }

        // Assert
        assertEquals(INVALID_TRANSACTION_DATE_RANGE, expenseError.errorCode)
        assertEquals(INVALID_TRANSACTION_DATE_RANGE, incomeError.errorCode)
        verify { repository wasNot Called }
    }
}
