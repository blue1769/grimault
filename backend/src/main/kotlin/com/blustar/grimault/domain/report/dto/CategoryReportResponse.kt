package com.blustar.grimault.domain.report.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.math.BigDecimal

@Schema(description = "대분류별 수입·지출 집계 응답")
data class CategoryReportResponse(
    val categoryId: Int,
    val categoryName: String,
    val amount: BigDecimal,
    val items: List<CategoryItemReportResponse>,
)

@Schema(description = "소분류별 수입·지출 집계 응답")
data class CategoryItemReportResponse(
    val categoryItemId: Int,
    val categoryItemName: String,
    val amount: BigDecimal,
)
