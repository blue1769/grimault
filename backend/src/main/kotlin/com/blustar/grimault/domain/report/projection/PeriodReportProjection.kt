package com.blustar.grimault.domain.report.projection

import java.math.BigDecimal

interface PeriodReportProjection {
    val period: String
    val amount: BigDecimal
}
