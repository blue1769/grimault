package com.blustar.grimault.domain.report.repository

import com.blustar.grimault.domain.ledger.entity.LedgerEntry
import com.blustar.grimault.domain.ledger.entity.LedgerEntryType
import com.blustar.grimault.domain.report.entity.ReportPeriodUnit
import com.blustar.grimault.domain.report.projection.AccountBalanceProjection
import com.blustar.grimault.domain.report.projection.CategoryItemReportProjection
import com.blustar.grimault.domain.report.projection.PeriodReportProjection
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import org.springframework.data.repository.query.Param
import java.time.LocalDate

interface ReportQueryRepository : Repository<LedgerEntry, Long> {

    @Query(
        """
        SELECT c.id AS categoryId,
               c.name AS categoryName,
               c.sortOrder AS categorySortOrder,
               i.id AS categoryItemId,
               i.name AS categoryItemName,
               i.sortOrder AS categoryItemSortOrder,
               SUM(CASE WHEN e.entryType = REVENUE THEN -e.amount ELSE e.amount END) AS amount
        FROM LedgerEntry e
        JOIN e.transaction t
        JOIN e.categoryItem i
        JOIN i.category c
        WHERE e.entryType = :entryType
          AND e.entryType IN (EXPENSE, REVENUE)
          AND t.transactionDate BETWEEN :startDate AND :endDate
          AND (:categoryId IS NULL OR c.id = :categoryId)
        GROUP BY c.id, c.name, c.sortOrder, i.id, i.name, i.sortOrder
        ORDER BY c.sortOrder ASC, c.id ASC, i.sortOrder ASC, i.id ASC
        """
    )
    fun findByCategory(
        @Param("entryType") entryType: LedgerEntryType,
        @Param("startDate") startDate: LocalDate,
        @Param("endDate") endDate: LocalDate,
        @Param("categoryId") categoryId: Int?,
    ): List<CategoryItemReportProjection>

    fun findByPeriod(
        entryType: LedgerEntryType,
        startDate: LocalDate,
        endDate: LocalDate,
        unit: ReportPeriodUnit,
    ): List<PeriodReportProjection> = when (unit) {
        ReportPeriodUnit.MONTH -> findByMonth(entryType, startDate, endDate)
        ReportPeriodUnit.YEAR -> findByYear(entryType, startDate, endDate)
    }

    @Query(
        """
        WITH aggregated AS (
            SELECT truncate(t.transactionDate, month) AS period,
                   SUM(CASE WHEN e.entryType = REVENUE THEN -e.amount ELSE e.amount END) AS amount
            FROM LedgerEntry e
            JOIN e.transaction t
            WHERE e.entryType = :entryType
              AND e.entryType IN (EXPENSE, REVENUE)
              AND t.transactionDate BETWEEN :startDate AND :endDate
            GROUP BY truncate(t.transactionDate, month)
        )
        SELECT format(cast(s AS LocalDate) AS 'yyyy-MM') AS period,
               coalesce(a.amount, 0) AS amount
        FROM generate_series(
            truncate(cast(:startDate AS LocalDate), month),
            truncate(cast(:endDate AS LocalDate), month),
            1 month
        ) s
        LEFT JOIN aggregated a ON a.period = cast(s AS LocalDate)
        ORDER BY cast(s AS LocalDate) ASC
        """
    )
    fun findByMonth(
        @Param("entryType") entryType: LedgerEntryType,
        @Param("startDate") startDate: LocalDate,
        @Param("endDate") endDate: LocalDate,
    ): List<PeriodReportProjection>

    @Query(
        """
        WITH aggregated AS (
            SELECT truncate(t.transactionDate, year) AS period,
                   SUM(CASE WHEN e.entryType = REVENUE THEN -e.amount ELSE e.amount END) AS amount
            FROM LedgerEntry e
            JOIN e.transaction t
            WHERE e.entryType = :entryType
              AND e.entryType IN (EXPENSE, REVENUE)
              AND t.transactionDate BETWEEN :startDate AND :endDate
            GROUP BY truncate(t.transactionDate, year)
        )
        SELECT format(cast(s AS LocalDate) AS 'yyyy') AS period,
               coalesce(a.amount, 0) AS amount
        FROM generate_series(
            truncate(cast(:startDate AS LocalDate), year),
            truncate(cast(:endDate AS LocalDate), year),
            1 year
        ) s
        LEFT JOIN aggregated a ON a.period = cast(s AS LocalDate)
        ORDER BY cast(s AS LocalDate) ASC
        """
    )
    fun findByYear(
        @Param("entryType") entryType: LedgerEntryType,
        @Param("startDate") startDate: LocalDate,
        @Param("endDate") endDate: LocalDate,
    ): List<PeriodReportProjection>

    @Query(
        """
        SELECT a.id AS accountId,
               a.name AS accountName,
               a.type AS type,
               coalesce(SUM(b.amount), 0) AS balance
        FROM Account a
        LEFT JOIN (
            SELECT e.account.id AS accountId,
                   t.transactionDate AS transactionDate,
                   e.amount AS amount
            FROM LedgerEntry e
            JOIN e.transaction t
        ) b ON b.accountId = a.id
           AND b.transactionDate BETWEEN a.openingDate AND :asOfDate
        WHERE a.type IN (ASSET, LIABILITY)
          AND a.openingDate <= :asOfDate
        GROUP BY a.id, a.name, a.type
        ORDER BY a.name ASC, a.id ASC
        """
    )
    fun findAccountBalances(
        @Param("asOfDate") asOfDate: LocalDate,
    ): List<AccountBalanceProjection>

}
