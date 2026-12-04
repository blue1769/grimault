package com.blustar.grimault.domain.ledger.repository

import com.blustar.grimault.domain.ledger.entity.Transaction
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface TransactionRepository : JpaRepository<Transaction, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Transaction t WHERE t.id = :id")
    fun findByIdForUpdate(@Param("id") id: Long): Transaction?

    @Query(
        """
        SELECT t
        FROM Transaction t
        JOIN FETCH t.entries
        WHERE t.type = OPENING_BALANCE
        AND EXISTS (
            SELECT 1
            FROM LedgerEntry e
            WHERE e.transaction = t
            AND e.account.id = :accountId
            AND e.entryType <> EQUITY
        )
    """
    )
    fun findOpeningBalance(@Param("accountId") accountId: Int): Transaction?

}