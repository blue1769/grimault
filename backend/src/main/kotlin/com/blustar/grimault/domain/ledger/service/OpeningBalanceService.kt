package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.repository.AccountRepository
import com.blustar.grimault.domain.ledger.repository.LedgerEntryRepository
import com.blustar.grimault.domain.ledger.repository.TransactionRepository
import org.springframework.stereotype.Service
import java.math.BigDecimal

@Service
class OpeningBalanceService(
    private val accountRepository: AccountRepository,
    private val transactionRepository: TransactionRepository,
    private val ledgerEntryRepository: LedgerEntryRepository,
) {

    fun findAll(accountIds: Collection<Int>): Map<Int, BigDecimal> {
        if (accountIds.isEmpty()) {
            return emptyMap()
        }

        val balances = ledgerEntryRepository
            .findOpeningBalances(accountIds)
            .associate { it.accountId to it.amount }

        return accountIds
            .associateWith { balances[it] ?: BigDecimal.ZERO }
    }

    fun find(accountId: Int): BigDecimal {
        return findAll(listOf(accountId)).getValue(accountId)
    }

    fun set(account: Account, amount: BigDecimal): BigDecimal {
        require(amount.signum() >= 0) {
            "Opening Balance must not be negative"
        }

        val transaction = transactionRepository.findOpeningBalance(requireNotNull(account.id))
        val currentAmount = transaction?.debit?.amount ?: BigDecimal.ZERO

        if (currentAmount.compareTo(amount) == 0) {
            return currentAmount
        }

        if (amount.signum() == 0) {
            transactionRepository.delete(requireNotNull(transaction))
            return BigDecimal.ZERO
        }

        val capital = accountRepository.findCapitalAccount()
            ?: throw IllegalStateException("Capital account not found")

        val updated = TransactionMapper.toOpeningBalanceEntity(
            current = transaction,
            account = account,
            capital = capital,
            amount = amount,
        )

        if (transaction == null) {
            transactionRepository.save(updated)
        }

        return amount
    }

}
