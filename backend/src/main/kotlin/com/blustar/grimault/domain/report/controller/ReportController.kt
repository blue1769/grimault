package com.blustar.grimault.domain.report.controller

import com.blustar.grimault.domain.report.dto.AccountBalanceResponse
import com.blustar.grimault.domain.report.dto.CategoryReportResponse
import com.blustar.grimault.domain.report.dto.PeriodReportResponse
import com.blustar.grimault.domain.report.entity.ReportPeriodUnit
import com.blustar.grimault.domain.report.service.ReportService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate

@Tag(name = "Report", description = "금융 거래 집계")
@RestController
@RequestMapping("/reports")
class ReportController(
    private val service: ReportService,
) {

    @Operation(summary = "분류별 지출 집계 조회")
    @GetMapping("/expenses/by-category")
    fun findExpensesByCategory(
        @RequestParam startDate: LocalDate,
        @RequestParam endDate: LocalDate,
        @RequestParam(required = false) categoryId: Int?,
    ): List<CategoryReportResponse> {
        return service.findExpensesByCategory(startDate, endDate, categoryId)
    }

    @Operation(summary = "분류별 수입 집계 조회")
    @GetMapping("/income/by-category")
    fun findIncomeByCategory(
        @RequestParam startDate: LocalDate,
        @RequestParam endDate: LocalDate,
        @RequestParam(required = false) categoryId: Int?,
    ): List<CategoryReportResponse> {
        return service.findIncomeByCategory(startDate, endDate, categoryId)
    }

    @Operation(summary = "기간별 지출 집계 조회")
    @GetMapping("/expenses/by-period")
    fun findExpensesByPeriod(
        @RequestParam startDate: LocalDate,
        @RequestParam endDate: LocalDate,
        @RequestParam unit: ReportPeriodUnit,
    ): List<PeriodReportResponse> {
        return service.findExpensesByPeriod(startDate, endDate, unit)
    }

    @Operation(summary = "기간별 수입 집계 조회")
    @GetMapping("/income/by-period")
    fun findIncomeByPeriod(
        @RequestParam startDate: LocalDate,
        @RequestParam endDate: LocalDate,
        @RequestParam unit: ReportPeriodUnit,
    ): List<PeriodReportResponse> {
        return service.findIncomeByPeriod(startDate, endDate, unit)
    }

    @Operation(summary = "계정별 누적 잔액 조회")
    @GetMapping("/account-balances")
    fun findAccountBalances(
        @RequestParam asOfDate: LocalDate,
    ): List<AccountBalanceResponse> {
        return service.findAccountBalances(asOfDate)
    }

}
