package com.blustar.grimault.domain.report.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.math.BigDecimal

@Schema(description = "기간 단위 수입·지출 집계 응답")
data class PeriodReportResponse(
    val period: String,
    val amount: BigDecimal,
)
