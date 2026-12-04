package com.blustar.grimault.domain.ledger.projection

import java.math.BigDecimal

interface OpeningBalanceProjection {
    val accountId: Int
    val amount: BigDecimal
}
