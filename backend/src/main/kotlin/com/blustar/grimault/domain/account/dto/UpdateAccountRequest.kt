package com.blustar.grimault.domain.account.dto

import com.blustar.grimault.domain.account.validation.ValidUpdateAccountRequest
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.PositiveOrZero
import jakarta.validation.constraints.Size
import java.math.BigDecimal

@Schema(description = "금융 계정 변경 요청")
@ValidUpdateAccountRequest
data class UpdateAccountRequest(
    @field:Size(max = 50)
    val name: String? = null,

    @field:PositiveOrZero
    val openingBalance: BigDecimal? = null,

    @field:Min(1)
    @field:Max(31)
    val settlementDay: Int? = null,

    @field:Min(-2)
    @field:Max(0)
    val startMonthOffset: Int? = null,

    @field:Min(1)
    @field:Max(31)
    val startDay: Int? = null,

    @field:Min(-2)
    @field:Max(0)
    val endMonthOffset: Int? = null,

    @field:Min(1)
    @field:Max(31)
    val endDay: Int? = null,
) {

    val hasNoUpdateFields = name == null &&
            openingBalance == null &&
            settlementDay == null &&
            startMonthOffset == null &&
            startDay == null &&
            endMonthOffset == null &&
            endDay == null

    val hasNoBillingPeriod = startMonthOffset == null &&
            startDay == null &&
            endMonthOffset == null &&
            endDay == null

    val hasCompleteBillingPeriod = startMonthOffset != null &&
            startDay != null &&
            endMonthOffset != null &&
            endDay != null

}
