package com.blustar.grimault.domain.ledger.repository

import com.blustar.grimault.domain.ledger.entity.LedgerEntry
import com.blustar.grimault.domain.ledger.projection.OpeningBalanceProjection
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface LedgerEntryRepository : JpaRepository<LedgerEntry, Long> {

    @Query(
        """
    SELECT e.account.id AS accountId,
           ABS(e.amount) AS amount
    FROM LedgerEntry e
    WHERE e.transaction.type = OPENING_BALANCE
    AND e.account.id IN :accountIds
    AND e.entryType <> EQUITY  
    """
    )
    fun findOpeningBalances(
        @Param("accountIds") accountIds: Collection<Int>,
    ): List<OpeningBalanceProjection>

}
