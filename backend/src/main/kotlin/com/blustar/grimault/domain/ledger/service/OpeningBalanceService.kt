package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.ledger.repository.LedgerEntryRepository
import org.springframework.stereotype.Service
import java.math.BigDecimal

@Service
class OpeningBalanceService(
    private val repository: LedgerEntryRepository,
) {

    fun findAll(accountIds: Collection<Int>): Map<Int, BigDecimal> {
        if (accountIds.isEmpty()) {
            return emptyMap()
        }

        val balances = repository
            .findOpeningBalances(accountIds)
            .associate { it.accountId to it.amount }

        return accountIds
            .associateWith { balances[it] ?: BigDecimal.ZERO }
    }

}
