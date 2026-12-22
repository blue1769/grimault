package com.blustar.grimault.domain.report.dto

import com.blustar.grimault.domain.account.entity.AccountType
import io.swagger.v3.oas.annotations.media.Schema
import java.math.BigDecimal

@Schema(description = "계정별 누적 잔액 응답")
data class AccountBalanceResponse(
    val accountId: Int,
    val accountName: String,
    val type: AccountType,
    val balance: BigDecimal,
)
