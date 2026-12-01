package com.blustar.grimault.domain.ledger.entity

data class EntryPair(
    val debit: EntrySubject,
    val credit: EntrySubject,
)
