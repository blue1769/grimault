package com.blustar.grimault.domain.report.projection

import com.blustar.grimault.domain.account.entity.AccountType
import java.math.BigDecimal

interface AccountBalanceProjection {
    val accountId: Int
    val accountName: String
    val type: AccountType
    val balance: BigDecimal
}
