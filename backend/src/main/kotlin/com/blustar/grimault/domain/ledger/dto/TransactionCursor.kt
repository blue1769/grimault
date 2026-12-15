package com.blustar.grimault.domain.ledger.dto

import com.blustar.grimault.global.pagination.Cursor
import java.time.LocalDate

data class TransactionCursor(
    val date: LocalDate,
    val id: Long,
) : Cursor
