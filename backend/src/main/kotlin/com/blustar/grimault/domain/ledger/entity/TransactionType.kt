package com.blustar.grimault.domain.ledger.entity

enum class TransactionType {
    SPENDING,
    INCOME_RECEIPT,
    TRANSFER,
    REFUND,
    OPENING_BALANCE,
    ;

    companion object {
        fun fromNameOrNull(name: String): TransactionType? =
            entries.firstOrNull { it.name.equals(name, true) }
    }

}
