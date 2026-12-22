package com.blustar.grimault.domain.report.service

import com.blustar.grimault.domain.ledger.entity.LedgerEntryType
import com.blustar.grimault.domain.report.dto.AccountBalanceResponse
import com.blustar.grimault.domain.report.dto.CategoryItemReportResponse
import com.blustar.grimault.domain.report.dto.CategoryReportResponse
import com.blustar.grimault.domain.report.dto.PeriodReportResponse
import com.blustar.grimault.domain.report.entity.ReportPeriodUnit
import com.blustar.grimault.domain.report.repository.ReportQueryRepository
import com.blustar.grimault.global.error.ErrorCode.INVALID_TRANSACTION_DATE_RANGE
import com.blustar.grimault.global.error.GrimaultException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Service
@Transactional(readOnly = true)
class ReportService(
    private val reportQueryRepository: ReportQueryRepository,
) {

    fun findExpensesByCategory(
        startDate: LocalDate,
        endDate: LocalDate,
        categoryId: Int? = null,
    ): List<CategoryReportResponse> {
        return findByCategory(LedgerEntryType.EXPENSE, startDate, endDate, categoryId)
    }

    fun findIncomeByCategory(
        startDate: LocalDate,
        endDate: LocalDate,
        categoryId: Int? = null,
    ): List<CategoryReportResponse> {
        return findByCategory(LedgerEntryType.REVENUE, startDate, endDate, categoryId)
    }

    fun findExpensesByPeriod(
        startDate: LocalDate,
        endDate: LocalDate,
        unit: ReportPeriodUnit,
    ): List<PeriodReportResponse> {
        return findByPeriod(LedgerEntryType.EXPENSE, startDate, endDate, unit)
    }

    fun findIncomeByPeriod(
        startDate: LocalDate,
        endDate: LocalDate,
        unit: ReportPeriodUnit,
    ): List<PeriodReportResponse> {
        return findByPeriod(LedgerEntryType.REVENUE, startDate, endDate, unit)
    }

    fun findAccountBalances(asOfDate: LocalDate): List<AccountBalanceResponse> {
        return reportQueryRepository.findAccountBalances(asOfDate)
            .map { row ->
                AccountBalanceResponse(
                    accountId = row.accountId,
                    accountName = row.accountName,
                    type = row.type,
                    balance = row.balance,
                )
            }
    }

    private fun findByCategory(
        entryType: LedgerEntryType,
        startDate: LocalDate,
        endDate: LocalDate,
        categoryId: Int?,
    ): List<CategoryReportResponse> {
        if (startDate.isAfter(endDate)) {
            throw GrimaultException(INVALID_TRANSACTION_DATE_RANGE, "Start date must not be after end date")
        }

        return reportQueryRepository.findByCategory(entryType, startDate, endDate, categoryId)
            .groupBy { it.categoryId }
            .map { (id, rows) ->
                val items = rows.map { row ->
                    CategoryItemReportResponse(
                        categoryItemId = row.categoryItemId,
                        categoryItemName = row.categoryItemName,
                        amount = row.amount,
                    )
                }

                CategoryReportResponse(
                    categoryId = id,
                    categoryName = rows.first().categoryName,
                    amount = items.sumOf { it.amount },
                    items = items,
                )
            }
    }

    private fun findByPeriod(
        entryType: LedgerEntryType,
        startDate: LocalDate,
        endDate: LocalDate,
        unit: ReportPeriodUnit,
    ): List<PeriodReportResponse> {
        if (startDate.isAfter(endDate)) {
            throw GrimaultException(INVALID_TRANSACTION_DATE_RANGE, "Start date must not be after end date")
        }

        return reportQueryRepository.findByPeriod(entryType, startDate, endDate, unit)
            .map { row ->
                PeriodReportResponse(
                    period = row.period,
                    amount = row.amount,
                )
            }
    }

}
