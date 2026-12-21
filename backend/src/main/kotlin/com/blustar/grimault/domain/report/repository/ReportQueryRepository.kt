package com.blustar.grimault.domain.report.repository

import com.blustar.grimault.domain.ledger.entity.LedgerEntry
import com.blustar.grimault.domain.ledger.entity.LedgerEntryType
import com.blustar.grimault.domain.report.projection.CategoryItemReportProjection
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

}
