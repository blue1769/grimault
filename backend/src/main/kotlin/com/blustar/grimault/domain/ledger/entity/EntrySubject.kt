package com.blustar.grimault.domain.ledger.entity

import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.entity.AccountType.*
import com.blustar.grimault.domain.category.entity.CategoryItem
import com.blustar.grimault.domain.category.entity.CategoryType.EXPENSE
import com.blustar.grimault.domain.category.entity.CategoryType.INCOME

sealed interface EntrySubject {

    val entryType: LedgerEntryType

    data class Financial(val account: Account) : EntrySubject {
        override val entryType: LedgerEntryType
            get() = when (account.type) {
                ASSET -> LedgerEntryType.ASSET
                LIABILITY -> LedgerEntryType.LIABILITY
                EQUITY -> LedgerEntryType.EQUITY
            }
    }

    data class Categorical(val item: CategoryItem) : EntrySubject {
        override val entryType: LedgerEntryType
            get() = when (item.category.type) {
                INCOME -> LedgerEntryType.REVENUE
                EXPENSE -> LedgerEntryType.EXPENSE
            }
    }

}
