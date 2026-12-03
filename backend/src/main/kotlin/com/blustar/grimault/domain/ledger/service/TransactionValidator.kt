package com.blustar.grimault.domain.ledger.service

import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.entity.AccountSubtype.*
import com.blustar.grimault.domain.account.entity.AccountType.*
import com.blustar.grimault.domain.category.entity.CategoryItem
import com.blustar.grimault.domain.category.entity.CategoryType.EXPENSE
import com.blustar.grimault.domain.category.entity.CategoryType.INCOME
import com.blustar.grimault.domain.ledger.entity.TransactionType
import com.blustar.grimault.domain.ledger.entity.TransactionType.*
import com.blustar.grimault.global.error.ErrorCode.INVALID_TRANSACTION_ACCOUNT
import com.blustar.grimault.global.error.ErrorCode.INVALID_TRANSACTION_CATEGORY
import com.blustar.grimault.global.error.GrimaultException
import java.time.LocalDate

object TransactionValidator {

    fun requireActiveAccount(account: Account) {
        if (!account.isActive) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Referenced account is inactive: ${account.id}",
            )
        }
    }

    fun requireValidOpeningDate(account: Account, date: LocalDate) {
        if (account.openingDate > date) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Transaction date $date precedes account opening date ${account.openingDate} (accountId: ${account.id})",
            )
        }
    }

    fun requireAllowedAccountSubtype(type: TransactionType, account: Account) {
        val allowedSubtypes = when (type) {
            SPENDING, REFUND -> setOf(BANK, CASH, PREPAID, CREDIT_CARD)
            INCOME_RECEIPT -> setOf(BANK, CASH, PREPAID)
            TRANSFER, OPENING_BALANCE -> null
        }

        if (allowedSubtypes == null) return

        if (account.subtype !in allowedSubtypes) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Account subtype not allowed for $type: ${account.subtype}",
            )
        }
    }

    fun requireSelectableCategoryItem(item: CategoryItem) {
        if (!item.category.isActive || !item.isActive) {
            throw GrimaultException(
                INVALID_TRANSACTION_CATEGORY,
                "Referenced category is inactive: ${item.id}",
            )
        }
    }

    fun requireMatchingCategoryType(type: TransactionType, item: CategoryItem) {
        val selectableCategoryType = when (type) {
            SPENDING, REFUND -> EXPENSE
            INCOME_RECEIPT -> INCOME
            TRANSFER, OPENING_BALANCE -> null
        }

        if (selectableCategoryType == null) return

        if (item.category.type != selectableCategoryType) {
            throw GrimaultException(
                INVALID_TRANSACTION_CATEGORY,
                "Category type not allowed for $type: ${item.category.type}",
            )
        }
    }

    fun requireValidTransferCombination(source: Account, target: Account) {
        val isValidCombination = when (source.type) {
            ASSET -> target.type in setOf(ASSET, LIABILITY)
            LIABILITY -> target.type == ASSET
            EQUITY -> false
        }

        if (!isValidCombination) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Invalid transfer account combination: ${source.type} -> ${target.type}",
            )
        }
    }

    fun requireDistinctAccounts(sourceAccountId: Int, targetAccountId: Int) {
        if (sourceAccountId == targetAccountId) {
            throw GrimaultException(
                INVALID_TRANSACTION_ACCOUNT,
                "Source and target accounts must be different: $sourceAccountId",
            )
        }
    }

}